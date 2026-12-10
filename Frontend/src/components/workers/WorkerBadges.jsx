import React from 'react';
import { verificationLabel } from '../../utils/workerDiscovery.js';

export function VerificationBadges({ worker }) {
  return (
    <span className={`pill ${worker.verificationStatus === 'VERIFIED' ? 'green' : 'orange'}`}>
      {verificationLabel(worker.verificationStatus)}
    </span>
  );
}
