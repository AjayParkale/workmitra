import { useEffect, useState, useSyncExternalStore } from 'react';
import { createAuthSession } from '../utils/authSession.js';

function sessionStorageIfAvailable() {
  try {
    return window.sessionStorage;
  } catch {
    return undefined;
  }
}

export default function useAuth() {
  const [auth] = useState(() => createAuthSession({ storage: sessionStorageIfAvailable() }));
  const session = useSyncExternalStore(auth.subscribe, auth.getSnapshot);

  useEffect(() => {
    auth.start();
    window.addEventListener('focus', auth.checkExpiry);
    document.addEventListener('visibilitychange', auth.checkExpiry);
    return () => {
      window.removeEventListener('focus', auth.checkExpiry);
      document.removeEventListener('visibilitychange', auth.checkExpiry);
      auth.stop();
    };
  }, [auth]);

  return { ...session, authenticate: auth.authenticate, retry: auth.retry, logout: auth.logout, withSession: auth.withSession };
}
