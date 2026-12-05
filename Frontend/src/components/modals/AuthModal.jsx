import React, { useEffect, useRef, useState } from 'react';
import Modal from '../ui/Modal.jsx';
import { validateAuthForm } from '../../utils/authValidation.js';

const EMPTY_VALUES = { fullName: '', email: '', phone: '', password: '', city: '', area: '' };

const FIELD_OPTIONS = {
  fullName: { label: 'Full name', autoComplete: 'name' },
  email: { label: 'Email', type: 'email', autoComplete: 'email' },
  phone: { label: 'Phone number', type: 'tel', autoComplete: 'tel', placeholder: '+91 9876543210' },
  password: { label: 'Password', type: 'password', placeholder: 'At least 12 characters' },
  city: { label: 'City', autoComplete: 'address-level2' },
  area: { label: 'Area' },
};

export default function AuthModal({ initialMode = 'register', onClose, onSubmit }) {
  const [mode, setMode] = useState(initialMode);
  const [role, setRole] = useState('CUSTOMER');
  const [values, setValues] = useState(EMPTY_VALUES);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const pending = useRef(false);
  const isLogin = mode === 'login';

  useEffect(() => {
    function closeOnEscape(event) {
      if (event.key === 'Escape' && !pending.current) onClose();
    }
    window.addEventListener('keydown', closeOnEscape);
    return () => window.removeEventListener('keydown', closeOnEscape);
  }, [onClose]);

  function updateField(field, value) {
    setValues((current) => ({ ...current, [field]: value }));
    setErrors((current) => ({ ...current, [field]: undefined }));
    setMessage('');
  }

  function switchMode() {
    setMode(isLogin ? 'register' : 'login');
    setValues((current) => ({ ...current, password: '' }));
    setErrors({});
    setMessage('');
  }

  async function handleSubmit(event) {
    event.preventDefault();
    if (pending.current) return;

    const validation = validateAuthForm(values, mode, role);
    setErrors(validation.errors);
    setMessage('');
    if (Object.keys(validation.errors).length) return;

    pending.current = true;
    setSubmitting(true);
    try {
      await onSubmit(mode, role, validation.fields);
    } catch (error) {
      const fieldErrors = {};
      for (const { field, code } of error.details ?? []) {
        if (Object.hasOwn(FIELD_OPTIONS, field)) {
          const label = FIELD_OPTIONS[field].label;
          fieldErrors[field] = code === 'REQUIRED' ? `${label} is required.` : `Check the ${label.toLowerCase()} you entered.`;
        }
      }
      setErrors(fieldErrors);
      setMessage(error.message);
    } finally {
      pending.current = false;
      setSubmitting(false);
    }
  }

  function renderField(field) {
    const { label, type = 'text', autoComplete, placeholder } = FIELD_OPTIONS[field];
    const id = `auth-${field}`;
    return (
      <div>
        <label className="label" htmlFor={id}>{label}</label>
        <input
          className="input"
          id={id}
          name={field}
          type={type}
          autoComplete={field === 'password' ? (isLogin ? 'current-password' : 'new-password') : autoComplete}
          placeholder={placeholder}
          required
          disabled={submitting}
          value={values[field]}
          aria-invalid={Boolean(errors[field])}
          aria-describedby={errors[field] ? `${id}-error` : undefined}
          onChange={(event) => updateField(field, event.target.value)}
        />
        {errors[field] && <p className="auth-error" id={`${id}-error`} role="alert">{errors[field]}</p>}
      </div>
    );
  }

  return (
    <Modal
      title={isLogin ? 'Welcome back' : 'Create your account'}
      eyebrow="WorkMitra accounts"
      onClose={() => { if (!pending.current) onClose(); }}
    >
      {!isLogin && (
        <>
          <p className="auth-description">Choose the type of account you want to create.</p>
          <div className="role-picker" aria-label="Account type">
            <button
              type="button"
              className={role === 'CUSTOMER' ? 'selected' : ''}
              aria-pressed={role === 'CUSTOMER'}
              disabled={submitting}
              onClick={() => { setRole('CUSTOMER'); setMessage(''); }}
            >
              👤 &nbsp; Customer / Farmer
            </button>
            <button
              type="button"
              className={role === 'WORKER' ? 'selected' : ''}
              aria-pressed={role === 'WORKER'}
              disabled={submitting}
              onClick={() => { setRole('WORKER'); setMessage(''); }}
            >
              👷 &nbsp; Worker
            </button>
          </div>
        </>
      )}

      <form className="form-stack" noValidate onSubmit={handleSubmit} aria-busy={submitting}>
        {!isLogin && renderField('fullName')}
        {renderField('email')}
        {!isLogin && renderField('phone')}
        {renderField('password')}
        {!isLogin && role === 'WORKER' && (
          <div className="form-grid form-grid-no-margin">
            {renderField('city')}
            {renderField('area')}
          </div>
        )}

        {message && <p className="auth-error" role="alert">{message}</p>}
        {submitting && <p className="auth-progress" role="status">Contacting WorkMitra…</p>}
        <button className="btn wide" type="submit" disabled={submitting}>
          {isLogin ? 'Log in' : 'Create account'}
        </button>
      </form>

      <div className="auth-switch">
        <button className="text-button" type="button" onClick={switchMode} disabled={submitting}>
          {isLogin ? 'New here? Create an account' : 'Already registered? Log in instead'}
        </button>
      </div>

      {!isLogin && <div className="privacy-note">Your phone number is kept out of public listings.</div>}
    </Modal>
  );
}
