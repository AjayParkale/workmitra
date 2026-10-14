import React from 'react';
import KpiCard from '../components/ui/KpiCard.jsx';

function VerificationQueue({ queue, onVerify }) {
  return (
    <div className="panel list-panel">
      <div className="title-row">
        <h3>Worker verification queue</h3>
        <span className="pill orange">Identity check</span>
      </div>

      {queue.map((worker) => (
        <div className="admin-row" key={worker.id}>
          <div className="avatar a3">{worker.ini}</div>
          <div className="info">
            <strong>{worker.name}</strong>
            <p>{worker.job} · {worker.area}</p>
          </div>

          {worker.status === 'Pending' ? (
            <div className="button-pair">
              <button
                className="btn sm secondary"
                type="button"
                onClick={() => onVerify(worker.id, 'Rejected')}
              >
                Reject
              </button>
              <button
                className="btn sm"
                type="button"
                onClick={() => onVerify(worker.id, 'Verified')}
              >
                Verify
              </button>
            </div>
          ) : (
            <span className={`pill ${worker.status === 'Verified' ? 'green' : 'orange'}`}>
              {worker.status}
            </span>
          )}
        </div>
      ))}
    </div>
  );
}

function ModerationPanel() {
  return (
    <aside className="panel right-panel">
      <h3>🛡️ Moderation tools</h3>
      <p className="moderation-description">
        These actions are part of the planned administrator workflow.
      </p>

      <ul className="mini-list">
        <li><span>Verify worker profiles</span><strong>✓</strong></li>
        <li><span>Review complaints</span><strong>✓</strong></li>
        <li><span>Manage user accounts</span><strong>✓</strong></li>
        <li><span>Track bookings</span><strong>✓</strong></li>
        <li><span>Detect suspicious reviews</span><strong>Planned</strong></li>
      </ul>

      <div className="status-box moderation-warning">
        <strong className="moderation-warning-title">🔒 Security design</strong>
        <p className="moderation-warning-description">
          In the production application, only authorized admins can access this page.
          This demo is public for preview purposes.
        </p>
      </div>
    </aside>
  );
}

export default function AdminDashboard({ queue, onVerify }) {
  const pendingCount = queue.filter((worker) => worker.status === 'Pending').length;

  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">Admin panel · Demo account</div>
          <h1>Platform overview</h1>
          <p>Manage worker verification, track platform activity and review issues.</p>
        </div>

        <div className="dashboard-grid">
          <div>
            <div className="kpis">
              <KpiCard title="Pending verifications" value={pendingCount} note="Review profiles" />
              <KpiCard title="Active bookings" value="12" note="In progress" />
              <KpiCard title="Open complaints" value="2" note="Awaiting resolution" />
            </div>
            <VerificationQueue queue={queue} onVerify={onVerify} />
          </div>
          <ModerationPanel />
        </div>
      </div>
    </section>
  );
}
