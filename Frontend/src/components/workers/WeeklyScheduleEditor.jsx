import React, { useCallback, useState } from 'react';
import useRequest from '../../hooks/useRequest.js';
import useAvailabilityAction from '../../hooks/useAvailabilityAction.js';
import { availabilityApi } from '../../utils/availabilityApi.js';
import { availabilityError, copyToEnabledDays, schedulePayload, schedulePreset, toggleDay } from '../../utils/availability.js';

const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

const presets = [
  ['Mon–Sat (9 AM – 6 PM)', 6],
  ['All days (9 AM – 6 PM)', 7],
  ['Clear all', 0],
];

function Shift({ slot, day, number, change, remove }) {
  const midnight = slot.endTime === '24:00';
  const label = `${day} shift ${number}`;
  return (
    <div className="week-shift">
      <input className="input" type="time" aria-label={`${label} start`}
        value={slot.startTime} onChange={(event) => change({ startTime: event.target.value })} />
      <span aria-hidden="true">–</span>
      <input className="input" type={midnight ? 'text' : 'time'} aria-label={`${label} end`}
        readOnly={midnight} value={slot.endTime} onChange={(event) => change({ endTime: event.target.value })} />
      <button type="button" className={`btn sm ${midnight ? '' : 'secondary'}`}
        aria-pressed={midnight} aria-label={`${label} ends at midnight (24:00)`}
        onClick={() => change({ endTime: midnight ? '' : '24:00' })}>24:00</button>
      <button className="btn sm secondary" type="button" onClick={remove}
        aria-label={`Remove ${label}`}>Remove</button>
    </div>
  );
}

export default function WeeklyScheduleEditor({ withSession }) {
  const load = useCallback((signal) => withSession(availabilityApi.schedules, signal), [withSession]);
  const request = useRequest(load);
  const action = useAvailabilityAction(withSession);
  const [draft, setDraft] = useState(null);
  const slots = draft ?? request.data?.slots;
  const canCopy = new Set(slots?.map((slot) => slot.dayOfWeek)).size > 1;

  function edit(next) {
    action.clear();
    setDraft(next);
  }

  function applyPreset(count) {
    if (draft && !action.success && !window.confirm('Replace your unsaved weekly hours with this preset?')) return;
    edit(schedulePreset(count));
  }

  function save(event) {
    event.preventDefault();
    action.submit((token, signal) => availabilityApi.replaceSchedule(token, schedulePayload(slots), signal),
      (saved) => setDraft(saved.slots), 'Schedule saved.');
  }

  return (
    <form onSubmit={save}>
      {request.loading && <p role="status">Loading schedule…</p>}
      {request.error && <>
        <p role="alert">{availabilityError(request.error)}</p>
        <button type="button" className="btn secondary" onClick={request.retry}>Retry schedule</button>
      </>}
      {slots && <fieldset disabled={action.busy}>
        <div className="button-pair week-presets">
          {presets.map(([name, count]) => (
            <button key={name} type="button" className="btn sm secondary" onClick={() => applyPreset(count)}>
              {name}
            </button>
          ))}
        </div>
        <p>Changes take effect when you save. Use Copy to copy a day’s shifts to all enabled days.</p>
        {days.map((day, index) => {
          const dayOfWeek = index + 1;
          const shifts = slots.filter((slot) => slot.dayOfWeek === dayOfWeek);
          const enabled = shifts.length > 0;
          return (
            <div className="week-day" key={day}>
              <label>
                <input type="checkbox" checked={enabled} onChange={() => edit(toggleDay(slots, dayOfWeek))} />
                {day}
              </label>
              {enabled ? <>
                <div className="week-shifts">
                  {shifts.map((slot, position) => (
                    <Shift key={position} slot={slot} day={day} number={position + 1}
                      change={(fields) => edit(slots.map((item) => item === slot ? { ...item, ...fields } : item))}
                      remove={() => edit(slots.filter((item) => item !== slot))} />
                  ))}
                </div>
                <div className="button-pair">
                  <button className="btn sm secondary" type="button" aria-label={`Add shift on ${day}`}
                    onClick={() => edit([...slots, { dayOfWeek, startTime: '', endTime: '' }])}>Add</button>
                  <button className="btn sm secondary" type="button" disabled={!canCopy}
                    aria-label={`Copy ${day} to all enabled days`}
                    onClick={() => edit(copyToEnabledDays(slots, dayOfWeek))}>Copy</button>
                </div>
              </> : <span className="subtle">Off</span>}
            </div>
          );
        })}
        {action.error && <p role="alert">{action.error}</p>}
        {action.success && <p role="status">{action.success}</p>}
        <button className="btn" type="submit">{action.busy ? 'Saving…' : 'Save Schedule'}</button>
      </fieldset>}
    </form>
  );
}
