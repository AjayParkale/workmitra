import React from 'react';
/**
 * A new worker has no rating yet, which is different from a bad rating.
 * Never display zero stars for workers without completed reviews.
 */
export function Ratings({ worker }) {
  if (worker.rating == null) {
    return <span className="pill orange">🆕 New · No reviews yet</span>;
  }

  return (
    <>
      <span className="rating-stars">★ {worker.rating.toFixed(1)}</span>{' '}
      <span className="muted review-count">({worker.reviews} reviews)</span>
    </>
  );
}

export function VerificationBadges({ worker }) {
  return (
    <>
      <span className={`pill ${worker.verified ? 'green' : 'orange'}`}>
        {worker.verified ? '✓ Verified' : 'Verification pending'}
      </span>{' '}
      {worker.newcomer && <span className="pill blue">New worker</span>}
    </>
  );
}
