import { AuthApiError, DEFAULT_BASE_URL } from './authApi.js';

export function isDatabaseId(value) {
  return typeof value === 'string' && /^[1-9][0-9]{0,18}$/.test(value) &&
    (value.length < 19 || value <= '9223372036854775807');
}

function queryString(values, allowed) {
  const params = new URLSearchParams();
  for (const key of allowed) {
    const value = values[key];
    if (value == null) continue;
    const text = String(value).trim();
    if (!text) continue;
    if (key.endsWith('Id') && !isDatabaseId(value)) throw new AuthApiError(`Invalid ${key}.`, 400);
    params.set(key, text);
  }
  return params.size ? `?${params}` : '';
}

export function workerErrorMessage(error) {
  if (error.status === 404) return 'This worker profile could not be found.';
  return error.message;
}

export function createWorkerRequest(baseUrl = import.meta.env?.VITE_API_BASE_URL || DEFAULT_BASE_URL, fetcher = fetch) {
  return async function request(path, { token, signal, fields, method = fields ? 'PUT' : 'GET' } = {}) {
    signal?.throwIfAborted();
    const headers = { Accept: 'application/json' };
    if (token) headers.Authorization = `Bearer ${token}`;
    if (fields) headers['Content-Type'] = 'application/json';
    const timeout = AbortSignal.timeout(10000);
    let response;
    try {
      response = await fetcher(`${baseUrl.replace(/\/+$/, '')}${path}`, {
        method,
        headers,
        body: fields ? JSON.stringify(fields) : undefined,
        signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
        ...(token && { cache: 'no-store' }),
      });
    } catch (error) {
      if (signal?.aborted) throw error;
      throw new AuthApiError('Could not reach the worker service. Please try again.');
    }

    if (method === 'DELETE' && response.status === 204) return;
    let body;
    try {
      body = await response.json();
    } catch (error) {
      if (signal?.aborted) throw error;
    }
    if (!response.ok) {
      const error = body?.error;
      throw new AuthApiError(error?.message || 'The worker request failed. Please try again.',
        response.status, error?.code, Array.isArray(error?.details) ? error.details : []);
    }
    if (!body) throw new AuthApiError('The worker service returned an unexpected response.');
    return body;
  };
}

export function createWorkerApi(baseUrl, fetcher) {
  const request = createWorkerRequest(baseUrl, fetcher);

  function skills(query = {}, signal) {
    return request('/skills' + queryString(query, ['page', 'pageSize', 'categoryId']), { signal });
  }

  return {
    skills,
    async catalog(signal) {
      const items = new Map();
      for (let page = 1; ; page += 1) {
        const result = await skills({ page, pageSize: 100 }, signal);
        for (const item of result.items) items.set(item.skillId, item);
        if (page >= result.pagination.totalPages) return [...items.values()];
      }
    },
    workers(query, signal) {
      return request('/workers' + queryString(query,
        ['page', 'pageSize', 'q', 'categoryId', 'skillId', 'city', 'area', 'verifiedOnly']), { signal });
    },
    worker(workerId, signal) {
      if (!isDatabaseId(workerId)) throw new AuthApiError('Invalid worker ID.', 400);
      return request(`/workers/${workerId}`, { signal });
    },
    owner(token, signal) {
      return request('/workers/me', { token, signal });
    },
    saveOwner(token, fields, signal) {
      return request('/workers/me', { token, fields, signal });
    },
  };
}

export const workerApi = createWorkerApi();
