import React, { useCallback, useEffect, useRef, useState } from 'react';

import SiteHeader from './components/layout/SiteHeader.jsx';
import SiteFooter from './components/layout/SiteFooter.jsx';
import WorkerProfileModal from './components/modals/WorkerProfileModal.jsx';
import WorkRequestModal from './components/modals/WorkRequestModal.jsx';
import BookingModal, { newDraft } from './components/modals/BookingModal.jsx';
import AuthModal from './components/modals/AuthModal.jsx';

import Home from './pages/Home.jsx';
import Workers from './pages/Workers.jsx';
import AIMatch from './pages/AIMatch.jsx';
import Bookings from './pages/Bookings.jsx';
import WorkerDashboard from './pages/WorkerDashboard.jsx';
import AdminDashboard from './pages/AdminDashboard.jsx';

import {
  demoWorkers,
  sampleVerification,
} from './data/demoData.js';
import { interpretRequirement } from './utils/matching.js';
import { DASHBOARD_ROLES, ROLE_LABELS } from './utils/authValidation.js';
import useAuth from './hooks/useAuth.js';
import useRequest from './hooks/useRequest.js';
import { workerApi } from './utils/workerApi.js';

const VALID_PAGES = ['home', 'workers', 'ai', 'bookings', 'worker', 'admin'];

function pageFromUrl() {
  const hash = window.location.hash.slice(1);
  return VALID_PAGES.includes(hash) ? hash : 'home';
}

function DashboardAccess({ requiredRole, session, onLogin }) {
  const { status, user, message, retry } = session;
  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <h1>{user ? 'Access restricted' : 'Account required'}</h1>
          {status === 'checking' && <p role="status">Verifying your session…</p>}
          {status === 'retry' && (
            <>
              <p role="alert">{message}</p>
              <button className="btn" type="button" onClick={retry}>Retry</button>
            </>
          )}
          {status === 'signedOut' && (
            <>
              {message && <p role="alert">{message}</p>}
              <p>Log in with a {ROLE_LABELS[requiredRole]} account to view this page.</p>
              <button className="btn" type="button" onClick={onLogin}>Log in</button>
            </>
          )}
          {user && <p role="alert">This page requires a {ROLE_LABELS[requiredRole]} account.</p>}
        </div>
      </div>
    </section>
  );
}

/**
 * Root component: owns shared demo data, page navigation and dialogs.
 * Individual page files only deal with the screen they display.
 */
export default function App() {
  const session = useAuth();
  // Page and search state
  const [page, setPage] = useState(pageFromUrl);
  const [menuOpen, setMenuOpen] = useState(false);
  const [directoryEntry, setDirectoryEntry] = useState(null);
  const [homePrompt, setHomePrompt] = useState('');
  const [aiText, setAiText] = useState('');
  const [aiResult, setAiResult] = useState(null);

  const [verificationQueue, setVerificationQueue] = useState(sampleVerification);

  // Popups and feedback messages
  const [modal, setModal] = useState(null);
  const [selectedWorkerId, setSelectedWorkerId] = useState(null);
  const [booking, setBooking] = useState(null);
  const [selection, setSelection] = useState(null);
  const [historyRevision, setHistoryRevision] = useState(0);
  const [demoBookingWorker, setDemoBookingWorker] = useState(null);
  const [toastMessage, setToastMessage] = useState('');
  const toastTimer = useRef(null);
  const authModalOpen = modal === 'login' || modal === 'register';
  const requiredRole = DASHBOARD_ROLES[page];
  const dashboardAllowed = session.status === 'signedIn' && session.user.role === requiredRole;

  if (selection && selection.owner !== session.user) setSelection(null);
  if (booking && booking.owner !== session.user) {
    setBooking(null);
    if (modal === 'invite') setModal(null);
  }

  const needsCatalog = page === 'home' || page === 'workers' || (page === 'worker' && dashboardAllowed);
  const catalog = useRequest(needsCatalog ? workerApi.catalog : null);

  const notify = useCallback((message) => {
    setToastMessage(message);
    clearTimeout(toastTimer.current);
    toastTimer.current = setTimeout(() => setToastMessage(''), 3500);
  }, []);

  const navigate = useCallback((nextPage, filters = null) => {
    const destination = VALID_PAGES.includes(nextPage) ? nextPage : 'home';

    if (destination === 'workers') setDirectoryEntry(filters);
    setPage(destination);
    setMenuOpen(false);

    if (window.location.hash.slice(1) !== destination) {
      window.location.hash = destination;
    }

    window.scrollTo(0, 0);
  }, []);

  // Browser back/forward buttons should also change the visible page.
  useEffect(() => {
    function onHashChange() {
      setPage(pageFromUrl());
      setMenuOpen(false);
      window.scrollTo(0, 0);
    }

    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  // Escape closes dialogs. Prevent background scrolling while they are open.
  useEffect(() => {
    if (!modal) return;

    function onEscape(event) {
      if (event.key === 'Escape' && !authModalOpen && modal !== 'invite') setModal(null);
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    document.addEventListener('keydown', onEscape);

    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener('keydown', onEscape);
    };
  }, [modal, authModalOpen]);

  useEffect(() => () => clearTimeout(toastTimer.current), []);

  function startMatchingFromHome() {
    const description = homePrompt.trim();
    setAiText(description);
    setAiResult(description.length >= 8 ? interpretRequirement(description) : null);
    navigate('ai');
  }

  function showWorkerProfile(workerId) {
    setSelectedWorkerId(workerId);
    setModal('profile');
  }

  function showDemoRequest(category) {
    const sample = demoWorkers.find((worker) => worker.category === category);
    if (!sample) {
      notify('No demo worker for this service.');
      return;
    }
    setDemoBookingWorker(sample);
    setModal('booking');
  }

  function openBooking(worker) {
    if (session.status === 'signedOut') {
      setModal('login');
      return;
    }
    if (session.user?.role !== 'CUSTOMER') {
      notify('Log in with a customer account to book a worker.');
      return;
    }
    if (booking && booking.worker.workerId !== worker.workerId) {
      if (!window.confirm('Discard your current booking draft? A saved request may remain open.')) return;
    }
    if (booking?.worker.workerId !== worker.workerId) {
      setBooking({ owner: session.user, worker, draft: newDraft(worker) });
    }
    setModal('invite');
  }

  function checkHistory() {
    setBooking(current => ({ ...current, checking: true }));
    showHistory();
  }

  function showHistory() {
    setModal(null);
    navigate('bookings');
  }

  function onBooked(detail) {
    setBooking(null);
    setSelection({ owner: session.user, id: detail.bookingId });
    setHistoryRevision(value => value + 1);
    showHistory();
  }

  function createDemoBooking() {
    setModal(null);
    notify('Demo work request created. No real worker was contacted.');
  }

  function reviewWorker(workerId, status) {
    setVerificationQueue((queue) =>
      queue.map((worker) =>
        worker.id === workerId ? { ...worker, status } : worker
      )
    );
    notify(`Demo worker profile ${status.toLowerCase()}.`);
  }

  async function handleAuthentication(mode, role, fields) {
    const user = await session.authenticate(mode, role, fields);
    setModal(null);
    if (user) {
      const dashboard = Object.keys(DASHBOARD_ROLES).find((name) => DASHBOARD_ROLES[name] === user.role);
      navigate(dashboard);
    }
  }

  return (
    <>
      <SiteHeader
        page={page}
        menuOpen={menuOpen}
        onMenuToggle={() => setMenuOpen((open) => !open)}
        onNavigate={navigate}
        onAuth={setModal}
        session={session}
        onLogout={() => {
          session.logout();
          setModal(null);
          navigate('home');
        }}
      />

      <main>
        {page === 'home' && (
          <Home
            prompt={homePrompt}
            setPrompt={setHomePrompt}
            onFindMatch={startMatchingFromHome}
            navigate={navigate}
            catalog={catalog}
            onService={(filters) => navigate('workers', filters)}
            notify={notify}
          />
        )}

        {page === 'workers' && (
          <Workers
            initialFilters={directoryEntry}
            catalog={catalog}
            onProfile={showWorkerProfile}
            onBook={openBooking}
            navigate={navigate}
          />
        )}

        {page === 'ai' && (
          <AIMatch
            text={aiText}
            setText={setAiText}
            result={aiResult}
            setResult={setAiResult}
            onBrowse={() => navigate('workers')}
            onDemoRequest={showDemoRequest}
            notify={notify}
          />
        )}

        {requiredRole && !dashboardAllowed && (
          <DashboardAccess requiredRole={requiredRole} session={session} onLogin={() => setModal('login')} />
        )}

        {page === 'bookings' && dashboardAllowed && <Bookings key={session.user.id} session={session} initialId={selection?.id} revision={historyRevision}
          onSelect={id => setSelection(id ? { owner: session.user, id } : null)}
          resume={booking && (() => setModal('invite'))}
          requestId={booking?.saved?.serviceRequestId}
          checking={booking?.checking}
          onChecked={() => setBooking(current => ({ ...current, checked: true, checking: false }))}
          onRecovered={onBooked} />}

        {page === 'worker' && dashboardAllowed && (
          <WorkerDashboard
            key={session.user.id}
            session={session}
            catalog={catalog}
          />
        )}

        {page === 'admin' && dashboardAllowed && (
          <AdminDashboard queue={verificationQueue} onVerify={reviewWorker} />
        )}
      </main>

      <SiteFooter />

      {modal === 'profile' && selectedWorkerId && (
        <WorkerProfileModal
          key={selectedWorkerId}
          workerId={selectedWorkerId}
          onBook={openBooking}
          onClose={() => setModal(null)}
        />
      )}

      {booking && booking.owner === session.user && (
        <BookingModal key={booking.worker.workerId} open={modal === 'invite'}
          booking={booking} update={changes => setBooking(current => ({ ...current, ...changes }))}
          withSession={session.withSession} onClose={() => setModal(null)}
          onHistory={checkHistory} onSuccess={onBooked} />
      )}

      {modal === 'booking' && demoBookingWorker && (
        <WorkRequestModal
          worker={demoBookingWorker}
          initialText={aiText.trim() || homePrompt.trim()}
          onClose={() => setModal(null)}
          onSubmit={createDemoBooking}
        />
      )}

      {authModalOpen && (
        <AuthModal
          key={modal}
          initialMode={modal}
          onClose={() => setModal(null)}
          onSubmit={handleAuthentication}
        />
      )}

      <div className={`toast ${toastMessage ? 'show' : ''}`} role="status" aria-live="polite">
        {toastMessage}
      </div>
    </>
  );
}
