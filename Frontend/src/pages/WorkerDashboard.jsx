import React from 'react';
import KpiCard from '../components/ui/KpiCard.jsx';

function IncomingRequests({ requests, onRequest }) {
  return (
    <div className="panel list-panel">
      <div className="title-row">
        <h3>📥 Incoming work requests</h3>
        <span className="pill orange">Action needed</span>
      </div>

      {requests.map((request) => (
        <div className="request-row" key={request.id}>
          <div>
            <h4>{request.job}</h4>
            <p>{request.customer} · {request.time} · {request.distance}</p>
          </div>

          {request.status === 'Pending' ? (
            <div className="button-pair">
              <button
                className="btn sm secondary"
                type="button"
                onClick={() => onRequest(request.id, 'Declined')}
              >
                Decline
              </button>
              <button
                className="btn sm"
                type="button"
                onClick={() => onRequest(request.id, 'Accepted')}
              >
                Accept
              </button>
            </div>
          ) : (
            <span className={`pill ${request.status === 'Accepted' ? 'green' : 'orange'}`}>
              {request.status}
            </span>
          )}
        </div>
      ))}
    </div>
  );
}

function WorkerProfilePanel({ available, setAvailable, notify }) {
  return (
    <aside className="panel right-panel">
      <h3>👷 My worker profile</h3>
      <p className="worker-profile-subtitle">Arjun Patil · Plumbing</p>
      <span className="pill green">✓ Verified</span>

      <div className="status-box">
        <div className="status-toggle">
          <span>Available for work</span>
          <button
            className={`switch ${available ? 'on' : ''}`}
            type="button"
            onClick={() => setAvailable(!available)}
            role="switch"
            aria-checked={available}
            aria-label="Available for work"
          />
        </div>
        <p className="availability-description">
          {available
            ? 'Your profile can appear in matching results when your schedule is free.'
            : 'Your profile is temporarily hidden from new requests.'}
        </p>
      </div>

      <strong className="profile-progress-title">Profile completeness</strong>
      <div className="profile-progress-track">
        <div className="profile-progress-fill" />
      </div>
      <small>85% complete · Add certifications to improve trust</small>

      <ul className="mini-list">
        <li><span>Skills</span><strong>Plumbing, Tap repair</strong></li>
        <li><span>Experience</span><strong>4 years</strong></li>
        <li><span>Starting price</span><strong>₹450 / visit</strong></li>
        <li><span>Service area</span><strong>Pune · 8 km</strong></li>
      </ul>

      <button
        className="btn secondary wide"
        type="button"
        onClick={() => notify('Profile editing will be implemented when the backend is connected.')}
      >
        ✎ Edit profile (preview)
      </button>
    </aside>
  );
}

export default function WorkerDashboard({ requests, onRequest, available, setAvailable, notify }) {
  const pendingCount = requests.filter((request) => request.status === 'Pending').length;

  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">Worker portal · Demo account</div>
          <h1>Welcome back, Arjun 👋</h1>
          <p>Manage your worker profile, availability, incoming work requests and completed jobs.</p>
        </div>

        <div className="dashboard-grid">
          <div>
            <div className="kpis">
              <KpiCard title="Pending requests" value={pendingCount} note="Awaiting response" />
              <KpiCard title="Completed jobs" value="24" note="Verified by clients" />
              <KpiCard
                title="Average rating"
                value={<>4.8<span className="kpi-rating"> ★</span></>}
                note="From 18 reviews"
              />
            </div>

            <IncomingRequests requests={requests} onRequest={onRequest} />

            <div className="panel list-panel upcoming-jobs">
              <div className="title-row">
                <h3>📅 Upcoming jobs</h3>
                <span className="pill teal">Confirmed</span>
              </div>
              <div className="request-row">
                <div>
                  <h4>Kitchen pipe repair</h4>
                  <p>Customer: Neha P. · Tomorrow, 10:00 AM</p>
                </div>
                <span className="pill green">Accepted</span>
              </div>
            </div>
          </div>

          <WorkerProfilePanel
            available={available}
            setAvailable={setAvailable}
            notify={notify}
          />
        </div>
      </div>
    </section>
  );
}
