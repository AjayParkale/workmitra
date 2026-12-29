import React, { useCallback, useState } from 'react';
import BookingDetail, { ist, label } from '../components/BookingDetail.jsx';
import useBookingAction from '../hooks/useBookingAction.js';
import useRequest from '../hooks/useRequest.js';
import { checkRequest } from '../utils/booking.js';
import { bookingApi, bookingError } from '../utils/bookingApi.js';

function BookingCard({ booking, onSelect, busy }) {
  const { bookingId, serviceRequestId, status, startAt, endAt, workerId } = booking;
  const progress = ['REQUESTED', 'ACCEPTED', 'IN_PROGRESS', 'COMPLETION_PENDING', 'COMPLETED'].indexOf(status) + 1;
  return <article className="panel booking-card">
    <div className="booking-top">
      <small>REQUEST #{serviceRequestId}</small>
      <span className={`pill ${status === 'COMPLETED' ? 'green' : 'orange'}`}>{label(status)}</span>
    </div>
    <h3>Booking #{bookingId} · Worker #{workerId}</h3>
    <p>{ist(startAt)} – {ist(endAt)}</p>
    {progress > 0 && <div className="booking-progress">
      {[1, 2, 3, 4, 5].map(stage => <span key={stage} className={progress >= stage ? 'done' : ''} />)}
    </div>}
    <div className="booking-bottom">
      <button type="button" className="btn sm secondary" disabled={busy} onClick={() => onSelect(bookingId)}>View booking</button>
    </div>
  </article>;
}

function RequestCheck({ withSession, requestId, onChecked, onRecovered, busy }) {
  const load = useCallback(signal => checkRequest(withSession, signal, requestId), [withSession, requestId]);
  const check = useRequest(load);
  return <section className="panel booking-card selected-booking">
    <h3>Request #{requestId}</h3>
    {check.loading && <p role="status">Checking all booking pages…</p>}
    {check.error && <>
      <p role="alert">{bookingError(check.error)}</p>
      <button type="button" className="btn secondary" onClick={check.retry}>Retry check</button>
    </>}
    {check.data && <>
      {check.data.attempts.filter(item => !['CANCELLED', 'REJECTED'].includes(item.status)).map(item => <button key={item.bookingId} type="button" className="btn sm secondary" disabled={busy}
        onClick={() => onRecovered(item)}>Open booking #{item.bookingId} · {label(item.status)}</button>)}
      {check.data.canRetry ? <>
        <p>No active or completed booking found for this request.</p>
        <button type="button" className="btn" disabled={busy} onClick={onChecked}>Review and retry invitation</button>
      </> : <p>This request already has an active or completed booking.</p>}
    </>}
  </section>;
}

export default function Bookings({ session, initialId, onSelect, resume, requestId, checking, onChecked, onRecovered, revision }) {
  const [page, setPage] = useState(1);
  const { withSession } = session;
  const load = useCallback(signal => withSession((token, s) => bookingApi.mine(token, s, page), signal),
    [withSession, page, revision]);
  const history = useRequest(load);
  const mutation = useBookingAction();
  const pagination = history.data?.pagination;

  return <section className="view active">
    <div className="container bookings-page">
      <div className="page-head">
        <div className="eyebrow page-eyebrow">Customer dashboard</div>
        <h1>My Bookings</h1>
        <p>Track requests, approve quotations and confirm completed work.</p>
        {resume && !checking && <button type="button" className="btn secondary" disabled={mutation.busy} onClick={resume}>
          {requestId ? 'Resume request #' + requestId : 'Resume booking draft'}
        </button>}
      </div>
      {checking && <RequestCheck withSession={withSession} requestId={requestId} onRecovered={onRecovered} busy={mutation.busy}
        onChecked={() => { onChecked(); resume(); }} />}
      {initialId && <section className="panel booking-card selected-booking">
        <div className="booking-top">
          <h3>Booking #{initialId}</h3>
          <button type="button" className="btn sm secondary" disabled={mutation.busy} onClick={() => onSelect(null)}>Close details</button>
        </div>
        <BookingDetail key={initialId} bookingId={initialId} session={session}
          mutation={mutation} refreshHistory={history.retry} onSelect={onSelect} />
      </section>}
      {history.loading && <p role="status">Loading bookings…</p>}
      {history.error && <>
        <p role="alert">{bookingError(history.error)}</p>
        <button type="button" className="btn secondary" onClick={history.retry}>Retry</button>
      </>}
      {history.data && <>
        {!history.data.items.length && <p>{page === 1 ? 'No bookings yet.' : 'No bookings on this page.'}</p>}
        <div className="booking-list">
          {history.data.items.map(item => <BookingCard key={item.bookingId} booking={item} busy={mutation.busy}
            onSelect={id => { onSelect(id); window.scrollTo(0, 0); }} />)}
        </div>
        {(page > 1 || pagination.totalPages > 1) && <nav className="button-pair" aria-label="Booking pages">
          <button type="button" className="btn secondary sm" disabled={page === 1}
            onClick={() => setPage(page - 1)}>Previous</button>
          <span>Page {page} of {pagination.totalPages}</span>
          <button type="button" className="btn secondary sm" disabled={page >= pagination.totalPages}
            onClick={() => setPage(page + 1)}>Next</button>
        </nav>}
      </>}
    </div>
  </section>;
}
