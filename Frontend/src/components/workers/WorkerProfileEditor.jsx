import React, { useEffect, useRef, useState } from 'react';
import { workerApi, workerErrorMessage } from '../../utils/workerApi.js';
import { inactiveSelection, profileDraft, profileFieldErrors, RATE_UNITS, validateWorkerProfile } from '../../utils/workerProfile.js';

const FIELD_LABELS = {
  bio: 'Public bio', experienceYears: 'Years of experience', rateAmount: 'Rate amount (INR)', rateUnit: 'Rate unit',
  city: 'City', area: 'Area', latitude: 'Latitude', longitude: 'Longitude', serviceRadiusKm: 'Service radius (km)',
};

function ProfileField({ name, value, issue, onChange }) {
  const id = `profile-${name}`;
  const required = ['experienceYears', 'city', 'area', 'serviceRadiusKm'].includes(name);
  const describedBy = [name === 'bio' && 'profile-bio-note', issue && `${id}-error`].filter(Boolean).join(' ');
  const props = {
    id, value, required, 'aria-invalid': !!issue, 'aria-describedby': describedBy || undefined,
    onChange: (event) => onChange(name, event.target.value),
  };
  return (
    <div className="form-field">
      <label className="label" htmlFor={id}>{FIELD_LABELS[name]}{required ? ' *' : ''}</label>
      {name === 'bio' ? <>
        <p id="profile-bio-note">Your bio is public. Keep private contact and location details out of it.</p>
        <textarea className="textarea" {...props} />
      </> : name === 'rateUnit' ? (
        <select className="select" {...props}>
          <option value="">No rate unit</option>
          {RATE_UNITS.map((unit) => <option key={unit} value={unit}>{unit[0] + unit.slice(1).toLowerCase()}</option>)}
        </select>
      ) : <input className="input" inputMode={name === 'experienceYears' ? 'numeric' :
        ['city', 'area'].includes(name) ? undefined : 'decimal'} {...props} />}
      {issue && <small className="profile-field-error" id={`${id}-error`}>{issue}</small>}
    </div>
  );
}

export default function WorkerProfileEditor({ profile, catalog, withSession, onSaved, onCancel }) {
  const [draft, setDraft] = useState(() => profileDraft(profile));
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);
  const pending = useRef(null);
  useEffect(() => () => pending.current?.abort(), []);

  const inactive = inactiveSelection(draft.skillIds, profile.inactiveSkillIds, catalog.data);
  const available = (catalog.data ?? []).filter(({ skillId }) => !profile.inactiveSkillIds.includes(skillId));

  function change(field, value) {
    setDraft((current) => ({ ...current, [field]: value }));
    setErrors((current) => ({ ...current, [field]: undefined }));
    setMessage('');
  }

  async function submit(event) {
    event.preventDefault();
    if (pending.current) return;
    const { errors: issues, payload } = validateWorkerProfile(draft, catalog.data, profile.inactiveSkillIds);
    setErrors(issues);
    if (!payload) {
      setMessage('Check the highlighted fields.');
      return;
    }

    const request = new AbortController();
    pending.current = request;
    setSaving(true);
    setMessage('');
    try {
      const saved = await withSession((token, signal) => workerApi.saveOwner(token, payload, signal), request.signal);
      if (!request.signal.aborted) onSaved(saved);
    } catch (error) {
      if (request.signal.aborted || error.name === 'AbortError') return;
      const fieldErrors = profileFieldErrors(error);
      setErrors(fieldErrors);
      setMessage(workerErrorMessage(error));
      if (fieldErrors.skillIds) catalog.retry();
    } finally {
      pending.current = null;
      if (!request.signal.aborted) setSaving(false);
    }
  }

  function field(name) {
    return <ProfileField name={name} value={draft[name]} issue={errors[name]} onChange={change} />;
  }

  return (
    <form className="worker-editor" noValidate onSubmit={submit}>
      <fieldset disabled={saving}>
        {field('bio')}
        <div className="form-grid">{field('city')}{field('area')}</div>
        <div className="form-grid">{field('experienceYears')}{field('serviceRadiusKm')}</div>
        <div className="form-grid">{field('rateAmount')}{field('rateUnit')}</div>
        <div className="form-grid">{field('latitude')}{field('longitude')}</div>
        <fieldset className="profile-skills" aria-describedby="profile-skills-note">
          <legend className="label">Skills</legend>
          <p id="profile-skills-note">A profile without active skills will be hidden from public discovery.</p>
          {catalog.loading && <p role="status">Loading available skills…</p>}
          {catalog.error && <p role="alert">Could not load skills. <button className="btn sm secondary" type="button" onClick={catalog.retry}>Retry</button></p>}
          {!!inactive.length && (
            <div className="status-box">
              <p>Remove or replace these inactive skills before saving.</p>
              {inactive.map((id) => (
                <button className="btn sm secondary" key={id} type="button"
                  onClick={() => change('skillIds', draft.skillIds.filter((skillId) => id !== skillId))}>
                  Remove {catalog.data?.find(({ skillId }) => skillId === id)?.name ?? `inactive skill #${id}`}
                </button>
              ))}
            </div>
          )}
          {available.map(({ skillId, name, category }) => (
            <label className="filter-check" key={skillId}>
              <input type="checkbox" checked={draft.skillIds.includes(skillId)}
                onChange={(event) => change('skillIds', event.target.checked ?
                  [...draft.skillIds, skillId] : draft.skillIds.filter((id) => id !== skillId))} />
              {name} · {category.name}
            </label>
          ))}
          {errors.skillIds && <small className="profile-field-error">{errors.skillIds}</small>}
        </fieldset>
        {(message || errors.form) && <p role="alert" className="profile-field-error">{errors.form || message}</p>}
        <div className="button-pair">
          <button className="btn" type="submit">{saving ? 'Saving…' : 'Save profile'}</button>
          <button className="btn secondary" type="button" onClick={onCancel}>Cancel</button>
        </div>
      </fieldset>
    </form>
  );
}
