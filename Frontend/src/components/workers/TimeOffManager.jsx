import React, { useCallback, useState } from 'react';
import useRequest from '../../hooks/useRequest.js';
import useAvailabilityAction from '../../hooks/useAvailabilityAction.js';
import { availabilityApi } from '../../utils/availabilityApi.js';
import { availabilityError, timeOffPayload } from '../../utils/availability.js';

const emptyForm = { fullDay: false, date: '', start: '', end: '', reason: '' };

function displayTime(value) {
  return value.slice(0, 16).replace('T', ' ');
}

function TimeOffList({ data, onDelete, onPage }) {
  const { items, pagination: { page, totalPages } } = data;
  return (
    <>
      {!items.length && <p>{page === 1 ? 'No current or upcoming time off.' : 'No periods on this page.'}</p>}
      {items.map(({ timeOffId, startAt, endAt, reason }) => (
        <div className="request-row" key={timeOffId}>
          <div>
            <strong>{displayTime(startAt)} – {displayTime(endAt)}</strong>
            {reason && <p>{reason}</p>}
          </div>
          <button type="button" className="btn secondary"
            onClick={() => onDelete(timeOffId, startAt, endAt)}>Delete</button>
        </div>
      ))}
      {(page > 1 || totalPages > 1) && <div className="button-pair">
        <button className="btn secondary" type="button" disabled={page <= 1}
          onClick={() => onPage(page - 1)}>Previous</button>
        <span>Page {page}{page <= totalPages && ` of ${totalPages}`}</span>
        <button className="btn secondary" type="button" disabled={page >= totalPages}
          onClick={() => onPage(page + 1)}>Next</button>
      </div>}
    </>
  );
}

export default function TimeOffManager({ withSession }) {
  const [page, setPage] = useState(1);
  const [form, setForm] = useState(emptyForm);
  const load = useCallback((signal) =>
    withSession((token, activeSignal) => availabilityApi.timeOff(token, page, activeSignal), signal), [withSession, page]);
  const request = useRequest(load);
  const action = useAvailabilityAction(withSession);

  function change(field, value) {
    action.clear();
    setForm({ ...form, [field]: value });
  }

  function create(event) {
    event.preventDefault();
    action.submit((token, signal) => availabilityApi.createTimeOff(token, timeOffPayload(form), signal),
      () => {
        setForm(emptyForm);
        setPage(1);
        request.retry();
      }, 'Time off added.');
  }

  function remove(id, startAt, endAt) {
    if (!window.confirm(`Delete time off from ${displayTime(startAt)} to ${displayTime(endAt)}?`)) return;
    action.submit((token, signal) => availabilityApi.deleteTimeOff(token, id, signal),
      () => {
        if (page > 1 && request.data.items.length === 1) setPage(page - 1);
        request.retry();
      }, 'Time off deleted.');
  }

  function dateField(field, label) {
    return (
      <label key={field}>
        <span className="label">{label}</span>
        <input className="input" type={field === 'date' ? 'date' : 'datetime-local'}
          required value={form[field]} onChange={(event) => change(field, event.target.value)} />
      </label>
    );
  }

  return (
    <div className="status-box">
      <h3>Time off</h3>
      <form onSubmit={create}>
        <fieldset disabled={action.busy}>
          <label>
            <input type="checkbox" checked={form.fullDay}
              onChange={(event) => change('fullDay', event.target.checked)} />
            Full day
          </label>
          <div className="form-grid">
            {form.fullDay ? dateField('date', 'Date') : <>
              {dateField('start', 'Start')}
              {dateField('end', 'End')}
            </>}
          </div>
          <label>
            <span className="label">Reason (optional, up to 500 characters)</span>
            <textarea className="textarea" value={form.reason}
              onChange={(event) => change('reason', event.target.value)} />
          </label>
          <button className="btn" type="submit">{action.busy ? 'Working…' : 'Add time off'}</button>
        </fieldset>
      </form>
      {action.error && <p role="alert">{action.error}</p>}
      {action.success && <p role="status">{action.success}</p>}
      <h4>Current and upcoming time off</h4>
      {request.loading && <p role="status">Loading time off…</p>}
      {request.error && <>
        <p role="alert">{availabilityError(request.error)}</p>
        <button className="btn secondary" type="button" onClick={request.retry}>Retry time off</button>
      </>}
      {request.data && <fieldset disabled={action.busy}>
        <TimeOffList data={request.data} onDelete={remove} onPage={setPage} />
      </fieldset>}
    </div>
  );
}
