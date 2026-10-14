import React from 'react';
import { Ratings, VerificationBadges } from './WorkerBadges.jsx';

/** Reused for every worker shown in the search results. */
export default function WorkerCard({ worker, onProfile, onBook }) {
  return (
    <article className="panel worker-card">
      <div className={`avatar ${worker.avatar}`} aria-hidden="true">
        {worker.ini}
      </div>

      <div>
        <h3>{worker.name}</h3>
        <p>📍 Pune, Maharashtra · {worker.dist} km away</p>

        <div className="worker-tags">
          <VerificationBadges worker={worker} />
          <span className="pill">{worker.category}</span>
        </div>

        <div>
          <Ratings worker={worker} />{' '}
          <span className="muted worker-experience">
            · {worker.exp ? `${worker.exp} yrs experience` : 'New profile'}
          </span>
        </div>

        <div className="worker-desc worker-description">{worker.desc}</div>

        <div className="worker-actions">
          <button className="btn sm secondary" type="button" onClick={() => onProfile(worker)}>
            View profile →
          </button>
          <button className="btn sm" type="button" onClick={() => onBook(worker)}>
            Send request
          </button>
        </div>
      </div>

      <div className="worker-price">
        <strong>₹{worker.price}</strong>
        <small>per {worker.rate}</small>
        <span className="pill teal">{worker.dist} km</span>
      </div>
    </article>
  );
}
