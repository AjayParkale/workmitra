import React, { useState } from 'react';
import Modal from '../ui/Modal.jsx';

/** Visual-only authentication form. No user account is actually created. */
export default function AuthModal({ initialMode = 'register', onClose, onSubmit }) {
  const [mode, setMode] = useState(initialMode);
  const [role, setRole] = useState('Customer');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const isLogin = mode === 'login';

  function handleSubmit(event) {
    event.preventDefault();
    onSubmit(role);

    // No password or personal details are sent anywhere in this demo.
    setName('');
    setEmail('');
    setPassword('');
  }

  return (
    <Modal
      title={isLogin ? 'Welcome back' : 'Create your account'}
      eyebrow="WorkMitra accounts"
      onClose={onClose}
    >
      <p className="auth-description">
        Choose your role to see the registration flow we'll develop.
      </p>

      <div className="role-picker">
        <button
          type="button"
          className={role === 'Customer' ? 'selected' : ''}
          onClick={() => setRole('Customer')}
        >
          👤 &nbsp; Customer / Farmer
        </button>
        <button
          type="button"
          className={role === 'Worker' ? 'selected' : ''}
          onClick={() => setRole('Worker')}
        >
          👷 &nbsp; Worker
        </button>
      </div>

      <form className="form-stack" onSubmit={handleSubmit}>
        {!isLogin && (
          <div>
            <label className="label" htmlFor="auth-name">Full name</label>
            <input
              className="input"
              id="auth-name"
              required
              placeholder="Enter full name"
              value={name}
              onChange={(event) => setName(event.target.value)}
            />
          </div>
        )}

        <div>
          <label className="label" htmlFor="auth-email">Email</label>
          <input
            className="input"
            id="auth-email"
            type="email"
            required
            placeholder="you@example.com"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
        </div>

        <div>
          <label className="label" htmlFor="auth-pass">Password</label>
          <input
            className="input"
            id="auth-pass"
            type="password"
            minLength={8}
            required
            placeholder="Minimum 8 characters"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
        </div>

        <button className="btn wide" type="submit">
          {isLogin ? 'Log in (demo)' : 'Create demo account'}
        </button>
      </form>

      <div className="auth-switch">
        <button
          className="text-button"
          type="button"
          onClick={() => setMode(isLogin ? 'register' : 'login')}
        >
          {isLogin ? 'New here? Create an account' : 'Already registered? Log in instead'}
        </button>
      </div>

      <div className="privacy-note">
        Demo interface only: no account is created, and your information is not saved or transmitted.
      </div>
    </Modal>
  );
}
