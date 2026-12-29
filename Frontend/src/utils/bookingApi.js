import { AuthApiError, DEFAULT_BASE_URL } from './authApi.js';
import { isDatabaseId } from './workerApi.js';

export function bookingError(error) {
  const issues = error.details?.map(({ field, code }) =>
    [field, code?.replaceAll('_', ' ').toLowerCase()].filter(Boolean).join(' '));
  return [error.message, ...(issues ?? [])].join(' ');
}

function id(value) {
  if (!isDatabaseId(value)) throw new Error('Invalid booking identifier.');
  return value;
}

function bookingPath(bookingId) {
  return `/bookings/${id(bookingId)}`;
}

function assignmentPath({ bookingId, assignmentId }) {
  return `${bookingPath(bookingId)}/assignments/${id(assignmentId)}`;
}

// Only validated decimal fields use raw numeric literals. JSON.stringify would
// turn small coordinates into exponents and strip trailing money decimals.
function serialize(fields) {
  const entries = Object.entries(fields).map(([key, value]) => {
    let literal = JSON.stringify(value);
    if (value != null && ['amount', 'budgetAmount'].includes(key)) {
      literal = value.toFixed(2);
    } else if (value != null && ['latitude', 'longitude'].includes(key)) {
      literal = value.toFixed(6);
    }
    return `${JSON.stringify(key)}:${literal}`;
  });
  return `{${entries.join(',')}}`;
}

export function createBookingApi(baseUrl = import.meta.env?.VITE_API_BASE_URL || DEFAULT_BASE_URL, fetcher = fetch) {
  const base = baseUrl.replace(/\/+$/, '');

  async function request(token, signal, path, fields) {
    signal?.throwIfAborted();
    const headers = { Accept: 'application/json', Authorization: `Bearer ${token}` };
    if (fields) headers['Content-Type'] = 'application/json';
    const timeout = AbortSignal.timeout(10000);
    let response;
    let data;
    try {
      response = await fetcher(base + path, {
        method: fields ? 'POST' : 'GET',
        headers,
        body: fields ? serialize(fields) : undefined,
        cache: 'no-store',
        signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
      });
      data = await response.json();
    } catch (error) {
      if (signal?.aborted) throw error;
      if (!response) throw new AuthApiError('Could not reach the booking service.');
    }
    signal?.throwIfAborted();
    if (!response.ok) {
      const error = data?.error;
      throw new AuthApiError(error?.message || 'The booking request failed.', response.status,
        error?.code, Array.isArray(error?.details) ? error.details : []);
    }
    const valid = path.startsWith('/bookings/mine?')
      ? Array.isArray(data?.items) && data.pagination
      : path === '/service-requests' ? isDatabaseId(data?.serviceRequestId)
        : isDatabaseId(data?.bookingId) && data.serviceRequest && data.assignments?.length === 1 &&
          Array.isArray(data.events);
    if (!valid) throw new AuthApiError('The booking service returned an unexpected response.');
    return data;
  }

  return {
    serviceRequest: (token, signal, fields) => request(token, signal, '/service-requests', fields),
    invite: (token, signal, serviceRequestId, workerId) =>
      request(token, signal, '/bookings', { serviceRequestId: id(serviceRequestId), workerId: id(workerId) }),
    mine(token, signal, page = 1, pageSize = 20) {
      if (!Number.isInteger(page) || page < 1 || page > 2147483647 ||
          !Number.isInteger(pageSize) || pageSize < 1 || pageSize > 100) {
        throw new Error('Invalid booking page.');
      }
      return request(token, signal, `/bookings/mine?page=${page}&pageSize=${pageSize}`);
    },
    detail: (token, signal, bookingId) => request(token, signal, bookingPath(bookingId)),
    respond: (token, signal, target, fields) => request(token, signal, assignmentPath(target) + '/respond', fields),
    quote: (token, signal, target, fields) => request(token, signal, assignmentPath(target) + '/quotations', fields),
    decide: (token, signal, quotationId, fields) => request(token, signal, `/quotations/${id(quotationId)}/respond`, fields),
    start: (token, signal, target) => request(token, signal, assignmentPath(target) + '/start', {}),
    complete: (token, signal, target, fields) => request(token, signal, assignmentPath(target) + '/complete', fields),
    resolve: (token, signal, target, fields) => request(token, signal, assignmentPath(target) + '/completion/respond', fields),
    cancel: (token, signal, bookingId, fields) => request(token, signal, bookingPath(bookingId) + '/cancel', fields),
  };
}

export const bookingApi = createBookingApi();
