import React, { useState } from 'react';
import Modal from '../ui/Modal.jsx';
import useBookingAction from '../../hooks/useBookingAction.js';
import { invitationFailure, inviteWorker, workType } from '../../utils/booking.js';

export function newDraft(worker) {
  return {
    skillId: worker.skills[0]?.skillId ?? '',
    description: '', address: '', startDate: '', endDate: '',
    dailyStartTime: '09:00', dailyEndTime: '18:00',
    budgetAmount: '', latitude: '', longitude: '',
  };
}

function Requirements({ worker, draft, onChange }) {
  const skill = worker.skills.find(item => item.skillId === draft.skillId);
  function field(name, label, type = 'text') {
    return <label className="label">{label}
      <input className="input" type={type} value={draft[name]}
        inputMode={type === 'text' && name !== 'address' ? 'decimal' : undefined}
        onChange={event => onChange(name, event.target.value)} />
    </label>;
  }

  return <>
    <label className="label">Skill
      <select className="input" value={draft.skillId} onChange={event => onChange('skillId', event.target.value)}>
        {worker.skills.map(item => <option key={item.skillId} value={item.skillId}>{item.name}</option>)}
      </select>
    </label>
    <p className="request-summary">{workType(skill) === 'AGRICULTURAL' ? 'Agricultural work' : 'Home service'} · 1 worker</p>
    <label className="label">Description (10–4000 characters)
      <textarea className="textarea" value={draft.description} onChange={event => onChange('description', event.target.value)}
        placeholder="Describe the work. Keep contact details and addresses private." />
    </label>
    <strong>Working hours · India Standard Time</strong>
    <div className="form-grid form-grid-no-margin">
      {field('startDate', 'Start date', 'date')}
      {field('endDate', 'Last working day', 'date')}
      {field('dailyStartTime', 'Daily start', 'time')}
      {draft.dailyEndTime === '24:00' ? <span>Daily end · 24:00</span> : field('dailyEndTime', 'Daily end', 'time')}
    </div>
    <label><input type="checkbox" checked={draft.dailyEndTime === '24:00'}
      onChange={event => onChange('dailyEndTime', event.target.checked ? '24:00' : '18:00')} /> End at midnight (24:00)</label>
    {field('budgetAmount', 'Indicative budget in INR (optional)')}
    {field('address', 'Private address (5–500 characters)')}
    <div className="form-grid form-grid-no-margin">
      {field('latitude', 'Latitude (optional)')}
      {field('longitude', 'Longitude (optional)')}
    </div>
    <p className="privacy-note">Your phone, description and location are shared with the worker after acceptance.
      Enter both coordinates together or leave both blank.</p>
  </>;
}

export default function BookingModal({ booking, update, withSession, onClose, onHistory, onSuccess, open }) {
  const { worker, draft, saved, failure } = booking;
  const { busy, submit } = useBookingAction();
  const [editing, setEditing] = useState(false);
  const checked = booking.checked;
  if (!open) return null;

  function send(event) {
    event.preventDefault();
    if (editing || failure?.lost || (failure?.check && !checked)) return;
    let confirmed = saved;
    update({ failure: null, checked: false, checking: false });
    submit(signal => inviteWorker({
      withSession, signal, worker, draft, saved,
      onSaved(value) {
        confirmed = value;
        update({ saved: value });
      },
    }), onSuccess, error => update({ failure: invitationFailure(error, confirmed) }));
  }

  function startOver() {
    update({ saved: null, failure: null, checked: false, checking: false });
    setEditing(false);
  }

  return <Modal title="Request this worker" eyebrow="Individual booking" large onClose={busy ? undefined : onClose}>
    <form className="form-stack booking-form" onSubmit={send}>
      <strong>{worker.fullName}</strong>
      {saved && <p>Request #{saved.serviceRequestId} is saved. Retrying sends only the invitation.</p>}
      <fieldset disabled={busy || !!saved || failure?.lost} className="form-stack">
        <Requirements worker={worker} draft={draft}
          onChange={(key, value) => update({ draft: { ...draft, [key]: value }, failure: null })} />
      </fieldset>
      {failure && <p role="alert">{failure.message}</p>}
      {failure?.check && !checked && <>
        <button type="button" className="btn secondary" onClick={onHistory}>Check My Bookings</button>
      </>}
      {failure?.check && checked && <p>History checked. No active booking found for this request.</p>}
      {editing ? <>
        <p>Changing requirements starts a new request. The previous request may remain open.</p>
        <button type="button" className="btn" onClick={startOver}>Start a new request</button>
        <button type="button" className="btn secondary" onClick={() => setEditing(false)}>Keep current request</button>
      </> : <>
        {!failure?.lost && <button type="submit" className="btn wide" disabled={busy || (failure?.check && !checked)}>
          {busy ? 'Sending…' : saved ? 'Retry invitation' : 'Confirm requirements and invite'}
        </button>}
        {(saved || failure?.lost) && <button type="button" className="btn secondary" disabled={busy}
          onClick={() => setEditing(true)}>Change requirements</button>}
      </>}
    </form>
  </Modal>;
}
