import { AuthApiError, createAuthApi, invalidatesSession } from './authApi.js';

export const TOKEN_KEY = 'workmitra.accessToken';
const MAX_TIMEOUT = 2147483647;
const EXPIRED_MESSAGE = 'Your session expired. Please log in again.';
const SIGNED_OUT = { status: 'signedOut', user: null, message: '' };
const CHECKING = { status: 'checking', user: null, message: '' };

export function tokenExpiry(token) {
  if (typeof token !== 'string' || !/^[\w-]+\.[\w-]+\.[\w-]+$/.test(token)) return null;
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const { exp } = JSON.parse(atob(payload));
    return Number.isSafeInteger(exp * 1000) && Number.isInteger(exp) && exp > 0 ? exp * 1000 : null;
  } catch {
    return null;
  }
}

export function createAuthSession({
  storage, api = createAuthApi(), now = Date.now, schedule = setTimeout, cancel = clearTimeout,
}) {
  const listeners = new Set();
  let token;
  let expiresAt;
  let timer;
  let verification;
  let submitting = false;

  try {
    token = storage?.getItem(TOKEN_KEY);
  } catch {
    // The session can still run in memory when browser storage is blocked.
  }
  expiresAt = tokenExpiry(token);
  let snapshot = token ? CHECKING : SIGNED_OUT;

  function publish(next) {
    snapshot = next;
    listeners.forEach((listener) => listener());
  }

  function storeToken(value) {
    try {
      if (value) storage?.setItem(TOKEN_KEY, value);
      else storage?.removeItem(TOKEN_KEY);
    } catch {
      // Keep the current tab usable if sessionStorage is unavailable.
    }
  }

  function stop() {
    verification?.abort();
    cancel(timer);
  }

  function logout(message = '') {
    stop();
    token = null;
    expiresAt = null;
    storeToken(null);
    publish({ ...SIGNED_OUT, message });
  }

  function checkExpiry() {
    cancel(timer);
    if (!token) return false;

    const remaining = expiresAt - now();
    if (expiresAt === null || remaining <= 0) {
      logout(expiresAt === null ? 'Your saved session is invalid. Please log in again.' : EXPIRED_MESSAGE);
      return false;
    }
    timer = schedule(checkExpiry, Math.min(remaining, MAX_TIMEOUT));
    return true;
  }

  async function verify() {
    if (!checkExpiry()) return null;
    verification?.abort();
    const request = new AbortController();
    verification = request;
    publish(CHECKING);

    try {
      const user = await api.currentAccount(token, request.signal);
      if (request.signal.aborted || !checkExpiry()) return null;
      if (user?.accountStatus === 'SUSPENDED' || user?.accountStatus === 'DEACTIVATED') {
        logout('This account is inactive.');
        return null;
      }
      if (typeof user?.fullName !== 'string' || user.accountStatus !== 'ACTIVE' ||
          !['CUSTOMER', 'WORKER', 'ADMIN'].includes(user.role)) {
        throw new AuthApiError('The account could not be verified. Please try again.');
      }
      publish({ status: 'signedIn', user, message: '' });
      return user;
    } catch (error) {
      if (request.signal.aborted || !checkExpiry()) return null;
      if (invalidatesSession(error)) {
        logout(error.message);
      } else {
        publish({ status: 'retry', user: null, message: error.message });
      }
      return null;
    }
  }

  async function authenticate(mode, role, fields) {
    if (submitting) return null;
    submitting = true;
    try {
      let response;
      try {
        response = await api.authenticate(mode, role, fields);
      } catch (error) {
        if (invalidatesSession(error)) logout();
        throw error;
      }
      const expiry = tokenExpiry(response.accessToken);
      if (response.tokenType !== 'Bearer' || expiry === null || expiry <= now()) {
        throw new AuthApiError('The authentication service returned an invalid session. Please try again.');
      }
      token = response.accessToken;
      expiresAt = expiry;
      storeToken(token);
      return await verify();
    } finally {
      submitting = false;
    }
  }

  async function withSession(operation, signal) {
    const currentSession = snapshot;
    const currentToken = token;
    const isCurrent = () => !signal?.aborted && snapshot === currentSession && token === currentToken;
    const stale = () => new DOMException('Session request cancelled.', 'AbortError');
    if (currentSession.status !== 'signedIn' || !checkExpiry() || signal?.aborted) throw stale();

    try {
      const result = await operation(currentToken, signal);
      if (!isCurrent() || !checkExpiry()) throw stale();
      return result;
    } catch (error) {
      if (!isCurrent() || !checkExpiry()) throw stale();
      if (invalidatesSession(error)) logout(error.message);
      throw error;
    }
  }

  return {
    withSession,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    getSnapshot: () => snapshot,
    start: verify,
    retry: verify,
    stop,
    checkExpiry,
    authenticate,
    logout,
  };
}
