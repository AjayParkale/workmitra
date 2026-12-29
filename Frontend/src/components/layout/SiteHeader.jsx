import React from 'react';
import { ROLE_LABELS } from '../../utils/authValidation.js';
const NAVIGATION_ITEMS = [
  { page: 'home', label: 'Home' },
  { page: 'workers', label: 'Find Workers' },
  { page: 'ai', label: 'AI Match Demo ✨' },
  { page: 'bookings', label: 'My Bookings' },
  { page: 'worker', label: 'For Workers' },
  { page: 'admin', label: 'Admin Demo' },
];

function Brand({ onHome }) {
  return (
    <a
      className="brand"
      href="#home"
      onClick={(event) => {
        event.preventDefault();
        onHome();
      }}
      aria-label="WorkMitra home"
    >
      <span className="brandmark">
        <svg viewBox="0 0 32 32" fill="none" aria-hidden="true">
          <circle cx="10" cy="9" r="4" fill="#087f83" />
          <circle cx="23" cy="10" r="4" fill="#ed8c49" />
          <path
            d="M4 21c0-4 3-7 7-7 3.8 0 6.8 2.6 7 6.3"
            stroke="#087f83"
            strokeWidth="4"
            strokeLinecap="round"
          />
          <path
            d="M16 24c0-5.1 3-8.2 7-8.2s6 3 6 8.2"
            stroke="#ed8c49"
            strokeWidth="4"
            strokeLinecap="round"
          />
          <path
            d="m12 25 4 3 6-7"
            stroke="#087f83"
            strokeWidth="3"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
      </span>
      <span>
        <span className="brandname">Work<em>Mitra</em></span>
        <span className="brandcaption">SMART LOCAL WORKER FINDER</span>
      </span>
    </a>
  );
}

/** Common navigation shown on every page. */
export default function SiteHeader({ page, menuOpen, onMenuToggle, onNavigate, onAuth, session, onLogout }) {
  const { status, user, message, retry } = session;
  return (
    <>
      <div className="announce">
        <strong>REACT FRONTEND PREVIEW</strong>
        {' '}· Live worker directory, availability and individual bookings. AI matching and admin tools are demos.
        {message && (status === 'signedOut' || status === 'retry') && <span role="status"> · {message}</span>}
      </div>

      <header className="topbar">
        <div className={`container navline ${user || status === 'retry' ? 'navline-with-account' : ''}`}>
          <Brand onHome={() => onNavigate('home')} />

          <nav className={`navlinks ${menuOpen ? 'open' : ''}`} aria-label="Main navigation">
            {NAVIGATION_ITEMS.map((item) => (
              <button
                key={item.page}
                type="button"
                className={`navlink ${page === item.page ? 'active' : ''}`}
                onClick={() => onNavigate(item.page)}
              >
                {item.label}
              </button>
            ))}
          </nav>

          <div className="navright">
            {user && (
              <span className="demo-bar account-label">
                <strong className="account-name" title={user.fullName}>{user.fullName}</strong>
                <span>{ROLE_LABELS[user.role]}</span>
              </span>
            )}
            {status === 'checking' && <span className="subtle account-status" role="status">Checking session…</span>}
            {status === 'retry' && (
              <button className="btn secondary sm auth-action" type="button" onClick={retry}>Retry</button>
            )}
            {(user || status === 'retry') && (
              <button className="btn secondary sm auth-action" type="button" onClick={onLogout}>Log out</button>
            )}
            {status === 'signedOut' && (
              <>
                <button className="btn secondary sm auth-action" type="button" onClick={() => onAuth('login')}>
                  Log in
                </button>
                <button className="btn sm" type="button" onClick={() => onAuth('register')}>
                  Get Started →
                </button>
              </>
            )}
            <button
              className="menu-toggle"
              type="button"
              onClick={onMenuToggle}
              aria-label="Toggle navigation"
              aria-expanded={menuOpen}
            >
              ☰
            </button>
          </div>
        </div>
      </header>
    </>
  );
}
