import React from 'react';
import { initials, rateLabel } from '../../utils/workerDiscovery.js';
import { VerificationBadges } from './WorkerBadges.jsx';

export default function WorkerCard({ worker, onProfile, onBook }) {
  return (
    <article className="panel worker-card">
      <div className="avatar a1" aria-hidden="true">{initials(worker.fullName)}</div>
      <div>
        <h3>{worker.fullName}</h3>
        <p>📍 {worker.area}, {worker.city}</p>
        <div className="worker-tags">
          <VerificationBadges worker={worker} />
          {worker.skills.map((skill) => <span className="pill" key={skill.skillId}>{skill.name}</span>)}
        </div>
        <div>
          <span className="pill orange">{worker.rating == null ? 'Not rated' : `★ ${worker.rating.toFixed(1)}`}</span>{' '}
          <span className="muted worker-experience">· {worker.experienceYears} {worker.experienceYears === 1 ? 'year' : 'years'} of experience</span>
        </div>
        {worker.bio && <div className="worker-desc worker-description">{worker.bio}</div>}
        <div className="worker-actions">
          <button className="btn sm secondary" type="button" onClick={() => onProfile(worker.workerId)}>View profile →</button>
          <button className="btn sm" type="button" onClick={() => onBook(worker)}>Request worker</button>
        </div>
      </div>
      <div className="worker-price"><strong>{rateLabel(worker)}</strong></div>
    </article>
  );
}
