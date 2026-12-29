import React, { useCallback, useState } from 'react';
import useRequest from '../hooks/useRequest.js';
import { bookingApi, bookingError } from '../utils/bookingApi.js';
import { actionFailure, bookingActions, checkRequest, latestReport, performAction } from '../utils/booking.js';

export function ist(timestamp) {
  return timestamp.replace('T', ' ').replace('+05:30', ' IST');
}

export function label(status) {
  return status.replaceAll('_', ' ').toLowerCase();
}

const titles = {
  accept: 'Accept', reject: 'Reject invitation', quote: 'Submit quotation', start: 'Start Job',
  complete: 'Report completion', approve: 'Approve quotation', decline: 'Reject quotation',
  confirm: 'Confirm completion', dispute: 'Dispute completion', cancel: 'Cancel booking', retry: 'Invite again',
};

function ActionFields({ action, draft, setDraft }) {
  function input(name, title, singleLine = false) {
    const Field = singleLine ? 'input' : 'textarea';
    return <label className="label">{title}
      <Field className={singleLine ? 'input' : 'textarea'} value={draft[name] ?? ''}
        onChange={event => setDraft({ ...draft, [name]: event.target.value })} />
    </label>;
  }
  if (action === 'quote') return <>
    {input('amount', 'Amount in INR', true)}
    {input('details', 'Details (optional, up to 2000 characters)')}
  </>;
  if (action === 'complete') return input('notes', 'Completion notes (optional, up to 2000 characters)');
  if (['cancel', 'reject', 'dispute'].includes(action)) return input('reason', 'Reason (1–1000 characters)');
  return null;
}

function BookingActions({ detail, session, busy, submit, draft, setDraft }) {
  const [action, setAction] = useState(null);
  const options = bookingActions(detail, session.user.role);
  const assignment = detail.assignments[0];
  const report = latestReport(detail.events, assignment.assignmentId);
  const proposed = assignment.quotations.find(q => q.status === 'PROPOSED');
  const title = name => name === 'quote' && assignment.quotations.length ? 'Revise quotation' : titles[name];

  if (!options.includes(action)) return <div className="button-pair">
    {options.map(name => <button className="btn sm" type="button" key={name} disabled={busy}
      onClick={() => setAction(name)}>{title(name)}</button>)}
  </div>;

  return <form className="form-stack" onSubmit={event => {
    event.preventDefault();
    submit(action, draft);
  }}>
    <strong>{title(action)}</strong>
    {['confirm', 'dispute'].includes(action) && <p>Report #{report.eventId} · {ist(report.occurredAt)}</p>}
    {['approve', 'decline'].includes(action) && <p>Quotation #{proposed.quotationId} · ₹{proposed.amount.toFixed(2)}</p>}
    {action === 'retry' && <p>Send a new invitation to {assignment.workerName} for request #{detail.serviceRequest.serviceRequestId}?</p>}
    <fieldset className="form-stack" disabled={busy}>
      <ActionFields action={action} draft={draft} setDraft={setDraft} />
      <div className="button-pair">
        <button type="submit" className="btn sm">{busy ? 'Submitting…' : title(action)}</button>
        <button type="button" className="btn sm secondary" onClick={() => setAction(null)}>Back</button>
      </div>
    </fieldset>
  </form>;
}

function JobDetails({ detail }) {
  const { serviceRequest: job, assignments: [worker], events } = detail;
  return <>
    <p>Request #{job.serviceRequestId} · {label(detail.status)}</p>
    <h3>{worker.workerName} · Worker #{worker.workerId}</h3>
    <p>Invitation {label(worker.responseStatus)} · Assignment {label(worker.assignmentStatus)}</p>
    <p>{label(job.workType)} · Skill #{job.skillId} · Daily {job.dailyStartTime}–{job.dailyEndTime} IST</p>
    <p>{ist(job.startAt)} – {ist(job.endAt)}</p>
    {job.budgetAmount != null && <p>Budget ₹{job.budgetAmount.toFixed(2)}</p>}
    {job.description && <p>{job.description}</p>}
    {job.address && <p>Address · {job.address}</p>}
    {job.latitude != null && job.longitude != null && <p>Coordinates · {job.latitude}, {job.longitude}</p>}
    {job.customerPhone && <p>Customer phone · {job.customerPhone}</p>}
    {worker.assignmentStatus === 'INVITED' && !job.address && <p>Private job details become available after acceptance.</p>}
    {worker.startedAt && <p>Started {ist(worker.startedAt)}</p>}
    {worker.cancellationReason && <p>{worker.cancelledByRole} · {worker.cancellationReason}</p>}
    <h3>Quotations</h3>
    {!worker.quotations.length && <p>No quotations yet.</p>}
    {worker.quotations.map(q => <div key={q.quotationId} className="request-row">
      <div>
        <strong>₹{q.amount.toFixed(2)} · {label(q.status)}</strong>
        <p>#{q.quotationId} · {ist(q.createdAt)} {q.replacesQuotationId && '· Replaces #' + q.replacesQuotationId}</p>
        {q.details && <p>{q.details}</p>}
        {q.approvedAt && <p>Approved {ist(q.approvedAt)}</p>}
      </div>
    </div>)}
    {worker.completion && <>
      <h3>Completion · {label(worker.completion.confirmationStatus)}</h3>
      <p>Reported {ist(worker.completion.workerReportedAt)}</p>
      {worker.completion.completionNotes && <p>{worker.completion.completionNotes}</p>}
    </>}
    <details>
      <summary>Booking timeline</summary>
      {events.map(event => <p key={event.eventId}>
        {ist(event.occurredAt)} · {label(event.actorRole)} · {label(event.eventType)} · {label(event.newStatus)}
        {event.note && ' · ' + event.note}
      </p>)}
    </details>
  </>;
}

export default function BookingDetail({ bookingId, session, refreshHistory, onSelect, mutation }) {
  const { withSession } = session;
  const load = useCallback(signal => withSession((token, s) => bookingApi.detail(token, s, bookingId), signal),
    [bookingId, withSession]);
  const request = useRequest(load);
  const { busy, submit } = mutation;
  const [message, setMessage] = useState(null);
  const [draft, setDraft] = useState({});

  function send(action, draft) {
    setMessage(null);
    submit(async signal => {
      if (action === 'retry') {
        const check = await checkRequest(withSession, signal, request.data.serviceRequest.serviceRequestId);
        if (!check.canRetry) throw new Error('This request already has an active or completed booking. Check My Bookings.');
      }
      return withSession((token, s) => performAction(bookingApi, token, s, request.data, action, draft), signal);
    },
      result => {
        setDraft({});
        setMessage({ success: 'Booking updated.' });
        if (result.bookingId !== bookingId) onSelect(result.bookingId);
        else request.retry();
        refreshHistory();
      },
      error => {
        const failure = actionFailure(error, action, request.data.serviceRequest.serviceRequestId);
        setMessage({ error: failure.message });
        if (failure.refresh) {
          request.retry();
          refreshHistory();
        }
      });
  }

  return <div className="booking-detail">
    {request.loading && <p role="status">Loading booking…</p>}
    {request.error && <>
      <p role="alert">{bookingError(request.error)}</p>
      <button type="button" className="btn secondary sm" onClick={request.retry}>Retry</button>
    </>}
    {request.data && <>
      <JobDetails detail={request.data} />
      <button type="button" className="btn sm secondary" disabled={busy}
        onClick={() => { request.retry(); refreshHistory(); }}>Refresh details</button>
      <BookingActions detail={request.data} session={session} busy={busy} submit={send}
        draft={draft} setDraft={setDraft} />
    </>}
    {message?.error && <p role="alert">{message.error}</p>}
    {message?.success && <p role="status">{message.success}</p>}
  </div>;
}
