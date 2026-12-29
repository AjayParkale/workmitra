import { useLayoutEffect, useRef, useState } from 'react';
import { availabilityError } from '../utils/availability.js';

export default function useAvailabilityAction(withSession) {
  const active = useRef(null);
  const [status, setStatus] = useState({});

  useLayoutEffect(() => () => active.current?.abort(), [withSession]);

  async function submit(operation, onSuccess, message) {
    if (active.current) return;
    const request = new AbortController();
    active.current = request;
    setStatus({ busy: true });
    try {
      const result = await withSession(operation, request.signal);
      if (request.signal.aborted) return;
      onSuccess(result);
      setStatus({ success: message });
    } catch (error) {
      if (!request.signal.aborted && error.name !== 'AbortError') {
        setStatus({ error: availabilityError(error) });
      }
    } finally {
      active.current = null;
    }
  }

  return { ...status, submit, clear: () => setStatus({}) };
}
