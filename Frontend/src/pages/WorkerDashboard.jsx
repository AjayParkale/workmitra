import React, { useCallback, useState } from 'react';
import WorkerProfileEditor from '../components/workers/WorkerProfileEditor.jsx';
import { VerificationBadges } from '../components/workers/WorkerBadges.jsx';
import useRequest from '../hooks/useRequest.js';
import { workerApi, workerErrorMessage } from '../utils/workerApi.js';
import { rateLabel } from '../utils/workerDiscovery.js';
import { inactiveSelection } from '../utils/workerProfile.js';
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

function WorkerProfilePanel({ session, catalog }) {
  const { withSession } = session;
  const load = useCallback((signal) => withSession(workerApi.owner, signal), [withSession]);
  const request = useRequest(load);
  const [savedProfile, setSavedProfile] = useState(null);
  const [editing, setEditing] = useState(false);
  const [saved, setSaved] = useState(false);
  const profile = savedProfile ?? request.data;
  const inactive = profile ? inactiveSelection(profile.skillIds, profile.inactiveSkillIds, catalog.data) : [];
  const skills = catalog.data?.filter(({ skillId }) => profile?.skillIds.includes(skillId) && !inactive.includes(skillId));

  function onSaved(updated) {
    setSavedProfile(updated);
    setSaved(true);
    setEditing(false);
  }

  return (
    <aside className="panel right-panel">
      <h3>👷 My worker profile</h3>
      {request.loading && <p role="status">Loading your profile…</p>}
      {request.error && <>
        <p role="alert">{workerErrorMessage(request.error)}</p>
        <button className="btn secondary" type="button" onClick={request.retry}>Retry</button>
      </>}
      {profile && <>
        <p className="worker-profile-subtitle">{profile.fullName}</p>
        <VerificationBadges worker={profile} />
        {saved && <p role="status">Profile saved.</p>}
        {editing ? <WorkerProfileEditor profile={profile} catalog={catalog} withSession={withSession}
          onSaved={onSaved} onCancel={() => setEditing(false)} /> : <>
          {profile.bio && <p className="worker-description">{profile.bio}</p>}
          <ul className="mini-list">
            <li><span>Skills</span><strong>{skills?.length ? skills.map(({ name }) => name).join(', ') :
              profile.skillIds.length && !catalog.data ? `${profile.skillIds.length} selected` : 'No active skills selected'}</strong></li>
            <li><span>Experience</span><strong>{profile.experienceYears} {profile.experienceYears === 1 ? 'year' : 'years'}</strong></li>
            <li><span>Rate</span><strong>{rateLabel(profile)}</strong></li>
            <li><span>Service area</span><strong>{profile.area}, {profile.city} · {profile.serviceRadiusKm} km radius</strong></li>
          </ul>
          {!!inactive.length && <p role="status">Some saved skills are inactive. Edit your profile to remove or replace them.</p>}
          {!profile.skillIds.length && <p>Add a skill to appear in public discovery.</p>}
          <button className="btn secondary wide" type="button" onClick={() => { setSaved(false); setEditing(true); }}>
            ✎ Edit profile
          </button>
        </>}
      </>}
    </aside>
  );
}

export default function WorkerDashboard({ session, catalog, requests, onRequest, available, setAvailable }) {
  const pendingCount = requests.filter((request) => request.status === 'Pending').length;

  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">Worker portal</div>
          <h1>Welcome back, {session.user.fullName} 👋</h1>
          <p>Manage the profile shown in the worker directory.</p>
        </div>

        <div className="dashboard-grid">
          <div>
            <h2>Work requests and scheduling demo</h2>
            <p>Sample activity and controls have no effect on your live profile or bookings.</p>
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
            <div className="panel list-panel status-box">
              <div className="status-toggle">
                <span>Demo availability</span>
                <button className={`switch ${available ? 'on' : ''}`} type="button"
                  onClick={() => setAvailable(!available)} role="switch"
                  aria-checked={available} aria-label="Demo availability" />
              </div>
            </div>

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

          <WorkerProfilePanel session={session} catalog={catalog} />
        </div>
      </div>
    </section>
  );
}
