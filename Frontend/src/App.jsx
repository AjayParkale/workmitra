import React, { useCallback, useEffect, useRef, useState } from 'react';

import SiteHeader from './components/layout/SiteHeader.jsx';
import SiteFooter from './components/layout/SiteFooter.jsx';
import WorkerProfileModal from './components/modals/WorkerProfileModal.jsx';
import WorkRequestModal from './components/modals/WorkRequestModal.jsx';
import AuthModal from './components/modals/AuthModal.jsx';

import Home from './pages/Home.jsx';
import Workers from './pages/Workers.jsx';
import AIMatch from './pages/AIMatch.jsx';
import Bookings from './pages/Bookings.jsx';
import WorkerDashboard from './pages/WorkerDashboard.jsx';
import AdminDashboard from './pages/AdminDashboard.jsx';

import {
  demoWorkers,
  sampleBookings,
  sampleRequests,
  sampleVerification,
} from './data/demoData.js';
import { interpretRequirement } from './utils/matching.js';

const VALID_PAGES = ['home', 'workers', 'ai', 'bookings', 'worker', 'admin'];

function pageFromUrl() {
  const hash = window.location.hash.slice(1);
  return VALID_PAGES.includes(hash) ? hash : 'home';
}

/**
 * Root component: owns shared demo data, page navigation and dialogs.
 * Individual page files only deal with the screen they display.
 */
export default function App() {
  // Page and search state
  const [page, setPage] = useState(pageFromUrl);
  const [menuOpen, setMenuOpen] = useState(false);
  const [category, setCategory] = useState('All');
  const [homePrompt, setHomePrompt] = useState('');
  const [aiText, setAiText] = useState('');
  const [aiResult, setAiResult] = useState(null);

  // Sample state (will be replaced by Spring Boot API data)
  const [bookings, setBookings] = useState(sampleBookings);
  const [requests, setRequests] = useState(sampleRequests);
  const [verificationQueue, setVerificationQueue] = useState(sampleVerification);
  const [available, setAvailable] = useState(true);

  // Popups and feedback messages
  const [modal, setModal] = useState(null);
  const [selectedWorker, setSelectedWorker] = useState(null);
  const [toastMessage, setToastMessage] = useState('');
  const toastTimer = useRef(null);

  const notify = useCallback((message) => {
    setToastMessage(message);
    clearTimeout(toastTimer.current);
    toastTimer.current = setTimeout(() => setToastMessage(''), 3500);
  }, []);

  const navigate = useCallback((nextPage) => {
    const destination = VALID_PAGES.includes(nextPage) ? nextPage : 'home';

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
      if (event.key === 'Escape') setModal(null);
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    document.addEventListener('keydown', onEscape);

    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener('keydown', onEscape);
    };
  }, [modal]);

  useEffect(() => () => clearTimeout(toastTimer.current), []);

  function browseCategory(selectedCategory) {
    setCategory(selectedCategory);
    navigate('workers');
  }

  function startMatchingFromHome() {
    const description = homePrompt.trim();
    setAiText(description);
    setAiResult(description.length >= 8 ? interpretRequirement(description) : null);
    navigate('ai');
  }

  function showWorkerProfile(worker) {
    setSelectedWorker(worker);
    setModal('profile');
  }

  function showWorkRequest(worker) {
    setSelectedWorker(worker);
    setModal('booking');
  }

  function createDemoBooking({ description, date, time }) {
    if (!selectedWorker) return;

    setBookings((currentBookings) => {
      const highestId = Math.max(1002, ...currentBookings.map((booking) => booking.id));
      const newBooking = {
        id: highestId + 1,
        name: selectedWorker.name,
        job: description,
        date: `${date} · ${time}`,
        status: 'Awaiting worker response',
        progress: 1,
      };

      return [newBooking, ...currentBookings];
    });

    setModal(null);
    navigate('bookings');
    notify('Demo work request created. No real worker was contacted.');
  }

  function respondToRequest(requestId, status) {
    setRequests((currentRequests) =>
      currentRequests.map((request) =>
        request.id === requestId ? { ...request, status } : request
      )
    );
    notify(`Demo request ${status.toLowerCase()}.`);
  }

  function reviewWorker(workerId, status) {
    setVerificationQueue((queue) =>
      queue.map((worker) =>
        worker.id === workerId ? { ...worker, status } : worker
      )
    );
    notify(`Demo worker profile ${status.toLowerCase()}.`);
  }

  function handleDemoAuthentication(role) {
    setModal(null);
    navigate(role === 'Worker' ? 'worker' : 'home');
    notify('This is a visual prototype. No real account was created.');
  }

  return (
    <>
      <SiteHeader
        page={page}
        menuOpen={menuOpen}
        onMenuToggle={() => setMenuOpen((open) => !open)}
        onNavigate={navigate}
        onAuth={setModal}
      />

      <main>
        {page === 'home' && (
          <Home
            prompt={homePrompt}
            setPrompt={setHomePrompt}
            onFindMatch={startMatchingFromHome}
            navigate={navigate}
            onCategory={browseCategory}
            notify={notify}
          />
        )}

        {page === 'workers' && (
          <Workers
            workers={demoWorkers}
            category={category}
            setCategory={setCategory}
            onProfile={showWorkerProfile}
            onBook={showWorkRequest}
            navigate={navigate}
            notify={notify}
          />
        )}

        {page === 'ai' && (
          <AIMatch
            text={aiText}
            setText={setAiText}
            result={aiResult}
            setResult={setAiResult}
            onResults={browseCategory}
            notify={notify}
          />
        )}

        {page === 'bookings' && <Bookings bookings={bookings} />}

        {page === 'worker' && (
          <WorkerDashboard
            requests={requests}
            onRequest={respondToRequest}
            available={available}
            setAvailable={setAvailable}
            notify={notify}
          />
        )}

        {page === 'admin' && (
          <AdminDashboard queue={verificationQueue} onVerify={reviewWorker} />
        )}
      </main>

      <SiteFooter />

      {modal === 'profile' && selectedWorker && (
        <WorkerProfileModal
          worker={selectedWorker}
          onClose={() => setModal(null)}
          onRequest={() => setModal('booking')}
        />
      )}

      {modal === 'booking' && selectedWorker && (
        <WorkRequestModal
          worker={selectedWorker}
          initialText={aiText.trim() || homePrompt.trim()}
          onClose={() => setModal(null)}
          onSubmit={createDemoBooking}
        />
      )}

      {(modal === 'login' || modal === 'register') && (
        <AuthModal
          initialMode={modal}
          onClose={() => setModal(null)}
          onSubmit={handleDemoAuthentication}
        />
      )}

      <div className={`toast ${toastMessage ? 'show' : ''}`} role="status" aria-live="polite">
        {toastMessage}
      </div>
    </>
  );
}
