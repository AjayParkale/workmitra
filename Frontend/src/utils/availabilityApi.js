import { AuthApiError } from './authApi.js';
import { createWorkerRequest, isDatabaseId } from './workerApi.js';

export function createAvailabilityApi(baseUrl, fetcher) {
  const request = createWorkerRequest(baseUrl, fetcher);
  const schedules = '/workers/me/schedules';
  const timeOff = '/workers/me/time-off';

  return {
    schedules(token, signal) {
      return request(schedules, { token, signal });
    },
    replaceSchedule(token, fields, signal) {
      return request(schedules, { token, fields, signal, method: 'PUT' });
    },
    timeOff(token, page, signal) {
      return request(`${timeOff}?page=${page}&pageSize=20`, { token, signal });
    },
    createTimeOff(token, fields, signal) {
      return request(timeOff, { token, fields, signal, method: 'POST' });
    },
    deleteTimeOff(token, id, signal) {
      if (!isDatabaseId(id)) throw new AuthApiError('Invalid time-off ID.', 400);
      return request(`${timeOff}/${id}`, { token, signal, method: 'DELETE' });
    },
  };
}

export const availabilityApi = createAvailabilityApi();
