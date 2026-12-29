import React, { useCallback, useState } from 'react';
import WeeklyScheduleEditor from '../components/workers/WeeklyScheduleEditor.jsx';
import TimeOffManager from '../components/workers/TimeOffManager.jsx';
import WorkerProfileEditor from '../components/workers/WorkerProfileEditor.jsx';
import { VerificationBadges } from '../components/workers/WorkerBadges.jsx';
import useBookingAction from '../hooks/useBookingAction.js';
import useRequest from '../hooks/useRequest.js';
import { workerApi, workerErrorMessage } from '../utils/workerApi.js';
import { rateLabel } from '../utils/workerDiscovery.js';
import { inactiveSelection } from '../utils/workerProfile.js';
import KpiCard from '../components/ui/KpiCard.jsx';
import BookingDetail, { ist, label } from '../components/BookingDetail.jsx';
import { allBookings, workerJobs } from '../utils/booking.js';
import { bookingError } from '../utils/bookingApi.js';

function JobList({ title, items, select, busy }) {
  return <section className="panel list-panel upcoming-jobs">
    <div className="title-row"><h3>{title}</h3></div>
    {!items.length && <p>No jobs here yet.</p>}
    {items.map(item => <div className="request-row" key={item.bookingId}>
      <div>
        <h4>Booking #{item.bookingId} · {label(item.status)}</h4>
        <p>Skill #{item.skillId} · {ist(item.startAt)} – {ist(item.endAt)}</p>
      </div>
      <button className="btn sm secondary" type="button" disabled={busy} onClick={() => select(item.bookingId)}>View booking</button>
    </div>)}
  </section>;
}

function WorkerBookings({ session }) {
  const { withSession } = session;
  const load = useCallback(signal => allBookings(withSession, signal), [withSession]);
  const history = useRequest(load);
  const mutation = useBookingAction();
  const [selected, setSelected] = useState(null);
  const jobs = history.data && workerJobs(history.data);

  function select(id) {
    setSelected(id);
    window.scrollTo(0, 0);
  }

  return <>
    {selected && <section className="panel booking-card selected-booking">
      <div className="booking-top">
        <h3>Booking #{selected}</h3>
        <button type="button" className="btn sm secondary" disabled={mutation.busy} onClick={() => setSelected(null)}>Close details</button>
      </div>
      <BookingDetail key={selected} bookingId={selected} session={session} mutation={mutation} refreshHistory={history.retry} />
    </section>}
    {history.loading && <p role="status">Loading bookings…</p>}
    {history.error && <>
      <p role="alert">{bookingError(history.error)}</p>
      <button className="btn secondary" type="button" onClick={history.retry}>Retry</button>
    </>}
    {jobs && <>
      <div className="kpis">
        <KpiCard title="Pending requests" value={jobs.pending.length} note="Awaiting response" />
        <KpiCard title="Completed jobs" value={jobs.completed} note="Confirmed by customers" />
        <KpiCard title="Upcoming jobs" value={jobs.upcoming.length} note="Accepted" />
      </div>
      <JobList title="📥 Incoming work requests" items={jobs.pending} select={select} busy={mutation.busy} />
      <JobList title="📅 Upcoming jobs" items={jobs.upcoming} select={select} busy={mutation.busy} />
      <JobList title="Work in progress" items={jobs.active} select={select} busy={mutation.busy} />
      <JobList title="Past bookings" items={jobs.past} select={select} busy={mutation.busy} />
    </>}
  </>;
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

function ManageAvailability({ withSession }) {
  const tabs = ['Weekly hours', 'Time off'];
  const [selected, setSelected] = useState(0);

  function navigate(event) {
    const positions = { ArrowLeft: 1 - selected, ArrowRight: 1 - selected, Home: 0, End: 1 };
    const next = positions[event.key];
    if (next === undefined) return;
    event.preventDefault();
    setSelected(next);
    event.currentTarget.children[next].focus();
  }

  return (
    <section className="panel list-panel availability">
      <h2>Manage Availability</h2>
      <p>All times are in India Standard Time (UTC+05:30). Time off overrides weekly hours.</p>
      <div className="button-pair" role="tablist" aria-label="Manage availability" onKeyDown={navigate}>
        {tabs.map((name, index) => (
          <button key={name} type="button" role="tab" id={`availability-tab-${index}`}
            aria-controls={`availability-panel-${index}`} aria-selected={selected === index}
            tabIndex={selected === index ? 0 : -1} onClick={() => setSelected(index)}
            className={`btn sm ${selected === index ? '' : 'secondary'}`}>
            {name}
          </button>
        ))}
      </div>
      <div role="tabpanel" id="availability-panel-0" aria-labelledby="availability-tab-0" hidden={selected !== 0}>
        <WeeklyScheduleEditor withSession={withSession} />
      </div>
      <div role="tabpanel" id="availability-panel-1" aria-labelledby="availability-tab-1" hidden={selected !== 1}>
        <TimeOffManager withSession={withSession} />
      </div>
    </section>
  );
}

export default function WorkerDashboard({ session, catalog }) {
  return (
    <section className="view active">
      <div className="container">
        <div className="page-head worker-welcome">
          <div className="eyebrow page-eyebrow">Worker portal</div>
          <h1>Welcome back, {session.user.fullName} 👋</h1>
          <p>Manage your availability and public worker profile.</p>
        </div>

        <div className="dashboard-grid">
          <div className="work-requests-heading">
            <h2>Work requests and bookings</h2>
          </div>
          <div>
            <WorkerBookings session={session} />
            <ManageAvailability withSession={session.withSession} />
          </div>

          <WorkerProfilePanel session={session} catalog={catalog} />
        </div>
      </div>
    </section>
  );
}
