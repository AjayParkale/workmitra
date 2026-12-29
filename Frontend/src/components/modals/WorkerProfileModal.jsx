import React, { useCallback } from 'react';
import Modal from '../ui/Modal.jsx';
import { VerificationBadges } from '../workers/WorkerBadges.jsx';
import { initials, rateLabel } from '../../utils/workerDiscovery.js';
import { workerApi, workerErrorMessage } from '../../utils/workerApi.js';
import useRequest from '../../hooks/useRequest.js';

export default function WorkerProfileModal({ workerId, onClose, onBook }) {
  const load = useCallback((signal) => workerApi.worker(workerId, signal), [workerId]);
  const { data: worker, error, loading, retry } = useRequest(load);

  return (
    <Modal title="Professional details" eyebrow="Worker profile" onClose={onClose} large>
      {loading && <p role="status">Loading worker profile…</p>}
      {error && <div>
        <p role="alert">{workerErrorMessage(error)}</p>
        {error.status !== 404 && <button className="btn secondary" type="button" onClick={retry}>Retry</button>}
      </div>}
      {worker && <>
        <div className="profile-top">
          <div className="avatar a1" aria-hidden="true">{initials(worker.fullName)}</div>
          <div>
            <h2>{worker.fullName}</h2>
            <p className="profile-location">📍 {worker.area}, {worker.city}</p>
            <VerificationBadges worker={worker} />
          </div>
        </div>
        <div className="profile-data">
          <div><strong>{worker.experienceYears} {worker.experienceYears === 1 ? 'year' : 'years'}</strong><small>Self-reported experience</small></div>
          <div><strong>{worker.rating == null ? 'Not rated' : `★ ${worker.rating.toFixed(1)}`}</strong><small>Rating</small></div>
          <div><strong>{rateLabel(worker)}</strong><small>Rate</small></div>
        </div>
        {worker.bio && <section className="profile-section"><h3>About this worker</h3><p>{worker.bio}</p></section>}
        <section className="profile-section">
          <h3>Skills & services</h3>
          <div className="worker-tags">
            {worker.skills.map((skill) => <span className="pill teal" key={skill.skillId}>{skill.name} · {skill.category.name}</span>)}
          </div>
        </section>
        <button className="btn wide" type="button" onClick={() => onBook(worker)}>Request worker</button>
      </>}
    </Modal>
  );
}
