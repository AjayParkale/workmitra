export const DEFAULT_BASE_URL = 'http://localhost:8080/api/v1';
const NETWORK_MESSAGE = 'Could not reach the authentication service. Please try again.';

const STATUS_MESSAGES = {
  400: 'Check the information you entered and try again.',
  401: 'Authentication required. Please log in.',
  403: 'Access denied.',
  409: 'An account already uses that email or phone number.',
};

export class AuthApiError extends Error {
  constructor(message, status = 0, code, details = []) {
    super(message);
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

export function invalidatesSession(error) {
  return error.status === 401 || (error.status === 403 && error.code === 'ACCOUNT_INACTIVE');
}

export function createAuthApi(baseUrl = import.meta.env?.VITE_API_BASE_URL || DEFAULT_BASE_URL, fetcher = fetch) {
  async function request(path, { fields, token, signal } = {}) {
    const headers = { Accept: 'application/json' };
    if (fields) headers['Content-Type'] = 'application/json';
    if (token) headers.Authorization = `Bearer ${token}`;

    const timeout = AbortSignal.timeout(10000);
    let response;
    let body;
    try {
      response = await fetcher(`${baseUrl.replace(/\/+$/, '')}${path}`, {
        method: fields ? 'POST' : 'GET',
        headers,
        body: fields ? JSON.stringify(fields) : undefined,
        signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
      });
      body = await response.json();
    } catch (error) {
      if (signal?.aborted) throw error;
      if (!response || timeout.aborted || !(error instanceof SyntaxError)) {
        throw new AuthApiError(NETWORK_MESSAGE);
      }
    }

    if (!response.ok) {
      const error = body?.error;
      throw new AuthApiError(
        error?.message || STATUS_MESSAGES[response.status] || 'The authentication service is unavailable. Please try again.',
        response.status,
        error?.code,
        Array.isArray(error?.details) ? error.details : [],
      );
    }
    if (!body) {
      throw new AuthApiError('The authentication service returned an unexpected response. Please try again.');
    }
    return body;
  }

  return {
    authenticate(mode, role, fields) {
      const path = mode === 'login' ? '/auth/login' : `/auth/register/${role.toLowerCase()}`;
      return request(path, { fields });
    },
    currentAccount(token, signal) {
      return request('/users/me', { token, signal });
    },
  };
}
