import React from 'react';
import Modal from '../ui/Modal.jsx';
import { VerificationBadges } from '../workers/WorkerBadges.jsx';

export default function WorkerProfileModal({ worker, onClose, onRequest }) {
  const experience = worker.exp ? `${worker.exp} years` : 'New worker';
  const rating = worker.rating == null ? 'Not rated' : `★ ${worker.rating.toFixed(1)}`;

  return (
    <Modal title="Professional details" eyebrow="Worker profile" onClose={onClose} large>
      <div className="profile-top">
        <div className={`avatar ${worker.avatar}`}>{worker.ini}</div>
        <div>
          <h2>{worker.name}</h2>
          <p className="profile-location">
            📍 Pune, Maharashtra · {worker.dist} km away
          </p>
          <div className="worker-tags">
            <VerificationBadges worker={worker} />
            <span className="pill">{worker.category}</span>
          </div>
        </div>
      </div>

      <div className="profile-data">
        <div>
          <strong>{experience}</strong>
          <small>Experience</small>
        </div>
        <div>
          <strong>{rating}</strong>
          <small>{worker.reviews} customer reviews</small>
        </div>
        <div>
          <strong>₹{worker.price}</strong>
          <small>Starting / {worker.rate}</small>
        </div>
      </div>

      <section className="profile-section">
        <h3>About this worker</h3>
        <p>{worker.desc}</p>
      </section>

      <section className="profile-section">
        <h3>Skills & services</h3>
        <div className="worker-tags">
          {worker.skills.map((skill) => (
            <span className="pill teal" key={skill}>✓ {skill}</span>
          ))}
        </div>
      </section>

      <section className="profile-section">
        <h3>Availability</h3>
        <p>🟢 Available for new requests · Booking date and time must be confirmed by the worker.</p>
      </section>

      <div className="privacy-note">
        🔒 Contact details remain private during initial discovery and can be shared when appropriate after acceptance.
      </div>

      <button className="btn wide" type="button" onClick={onRequest}>
        Send work request →
      </button>
    </Modal>
  );
}
