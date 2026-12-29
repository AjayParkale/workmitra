import { nextMidnight, timestamp } from './availability.js';
import { isDatabaseId } from './workerApi.js';
import { bookingApi, bookingError } from './bookingApi.js';

export function workType(skill) {
  if (skill?.category?.slug === 'home-services') return 'HOME_SERVICE';
  if (skill?.category?.slug === 'agriculture') return 'AGRICULTURAL';
}

function text(value, field, min, max) {
  if (value != null && typeof value !== 'string') throw new Error(field + ' must be text.');
  const trimmed = (value ?? '').replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '');
  const length = [...trimmed].length;
  if (length < min || length > max || /[\0\uD800-\uDFFF]/u.test(trimmed)) {
    throw new Error(field + ' must contain ' + (min ? min + '–' : 'up to ') + max + ' valid characters.');
  }
  return trimmed || null;
}

function decimal(value, field, scale, limit, required = false) {
  if (!required && (value == null || value === '')) return null;
  const pattern = new RegExp('^-?\\d+(?:\\.\\d{1,' + scale + '})?$');
  if (typeof value !== 'string' || !pattern.test(value) || Math.abs(Number(value)) > limit ||
      (scale === 2 && Number(value) < 0)) {
    throw new Error(field + ' must be between ' + (scale === 2 ? 0 : -limit) + ' and ' + limit +
      ' with up to ' + scale + ' decimal places.');
  }
  return Number(value);
}

export function requirements(draft, worker, now = Date.now()) {
  const { skillId, startDate, endDate, dailyStartTime, dailyEndTime } = draft;
  const type = workType(worker.skills?.find(skill => skill.skillId === skillId));
  if (!isDatabaseId(worker.workerId) || !isDatabaseId(skillId) || !type) {
    throw new Error('Choose an active skill for this worker.');
  }
  if (![startDate, endDate, dailyStartTime, dailyEndTime].every(value => typeof value === 'string')) {
    throw new Error('Enter the dates and daily working hours.');
  }
  const startAt = timestamp(startDate + 'T' + dailyStartTime);
  // Validate the selected calendar date before advancing a midnight boundary.
  timestamp(endDate + 'T00:00');
  const endAt = timestamp(dailyEndTime === '24:00' ? nextMidnight(endDate) : endDate + 'T' + dailyEndTime);
  if (Date.parse(startAt) <= now || endDate < startDate || dailyEndTime <= dailyStartTime) {
    throw new Error('Choose a future start, an end date on or after the start date and later daily end time.');
  }
  const latitude = decimal(draft.latitude, 'Latitude', 6, 90);
  const longitude = decimal(draft.longitude, 'Longitude', 6, 180);
  if ((latitude === null) !== (longitude === null)) throw new Error('Enter both coordinates or leave both blank.');
  return {
    description: text(draft.description, 'Description', 10, 4000),
    skillId, workType: type, workersRequired: 1, startAt, endAt, dailyStartTime, dailyEndTime,
    budgetAmount: decimal(draft.budgetAmount, 'Budget', 2, 9999999999.99),
    address: text(draft.address, 'Address', 5, 500), latitude, longitude,
  };
}

export function quotation({ amount, details }, replacesQuotationId) {
  if (replacesQuotationId !== null && !isDatabaseId(replacesQuotationId)) throw new Error('Invalid previous quotation.');
  return {
    amount: decimal(amount, 'Amount', 2, 9999999999.99, true),
    details: text(details, 'Details', 0, 2000),
    replacesQuotationId,
  };
}

export function reason(value) {
  return { reason: text(value, 'Reason', 1, 1000) };
}

export function latestReport(events, assignmentId) {
  return events.findLast(event => event.assignmentId === assignmentId && event.eventType === 'COMPLETION_REPORTED');
}

export function bookingActions(detail, role, now = Date.now()) {
  const { status, assignments: [assignment], events, serviceRequest } = detail;
  const { assignmentStatus, responseStatus, quotations, assignmentId, completion } = assignment;
  const actions = [];
  const customer = role === 'CUSTOMER';
  if (!customer && role !== 'WORKER') return actions;
  if (status === 'REQUESTED' && assignmentStatus === 'INVITED' && responseStatus === 'PENDING') {
    return customer ? ['cancel'] : ['accept', 'reject'];
  }
  if (customer && ['REJECTED', 'CANCELLED'].includes(status) && assignmentStatus === 'CANCELLED' &&
      Date.parse(serviceRequest.startAt) > now) return ['retry'];
  if (responseStatus !== 'ACCEPTED') return actions;
  if (status === 'COMPLETION_PENDING' && assignmentStatus === status && customer &&
      completion?.confirmationStatus === 'REPORTED' && latestReport(events, assignmentId)) {
    return ['confirm', 'dispute'];
  }
  const accepted = status === 'ACCEPTED' && assignmentStatus === 'CONFIRMED';
  const working = status === 'IN_PROGRESS' && assignmentStatus === status;
  if (!accepted && !working) return actions;
  const proposed = quotations.some(q => q.status === 'PROPOSED');
  const approved = quotations.some(q => q.status === 'APPROVED');
  if (customer) {
    if (proposed) actions.push('approve', 'decline');
  } else {
    if (!proposed && (accepted || quotations.length)) actions.push('quote');
    if (accepted && approved) actions.push('start');
    if (working && approved && !proposed) actions.push('complete');
  }
  return [...actions, 'cancel'];
}

export function performAction(api, token, signal, detail, action, draft) {
  const { bookingId, assignments: [assignment], events, serviceRequest } = detail;
  const { assignmentId, workerId, quotations } = assignment;
  const target = { bookingId, assignmentId };
  switch (action) {
    case 'accept': return api.respond(token, signal, target, { decision: 'ACCEPT' });
    case 'reject': return api.respond(token, signal, target, { decision: 'REJECT', ...reason(draft.reason) });
    case 'quote': return api.quote(token, signal, target, quotation(draft, quotations.at(-1)?.quotationId ?? null));
    case 'approve':
    case 'decline':
      return api.decide(token, signal, quotations.find(q => q.status === 'PROPOSED').quotationId,
        { decision: action === 'approve' ? 'APPROVE' : 'REJECT' });
    case 'start': return api.start(token, signal, target);
    case 'complete': return api.complete(token, signal, target, { completionNotes: text(draft.notes, 'Notes', 0, 2000) });
    case 'confirm':
    case 'dispute': {
      const report = latestReport(events, assignmentId);
      if (!isDatabaseId(report?.eventId)) throw new Error('A current completion report is required.');
      return api.resolve(token, signal, target, {
        decision: action === 'confirm' ? 'CONFIRM' : 'DISPUTE',
        reportEventId: report.eventId,
        ...(action === 'dispute' && reason(draft.reason)),
      });
    }
    case 'cancel': return api.cancel(token, signal, bookingId, reason(draft.reason));
    case 'retry': return api.invite(token, signal, serviceRequest.serviceRequestId, workerId);
    default: throw new Error('Unknown booking action.');
  }
}

export function uncertain(error) {
  return error.status === 0 || error.status >= 500;
}

export function actionFailure(error, action, requestId) {
  const stale = error.code === 'STALE_REPORT';
  if (action === 'retry' && (uncertain(error) || error.code === 'ACTIVE_BOOKING_EXISTS')) {
    return { ...invitationFailure(error, { serviceRequestId: requestId }), refresh: true };
  }
  const message = stale ? 'The report changed. Review the latest report and choose again.'
    : uncertain(error) ? 'The outcome is uncertain. Check the refreshed details before repeating this action.' : '';
  return { message: [bookingError(error), message].join(' '), refresh: stale || uncertain(error) || error.status === 409 };
}

export async function inviteWorker({ api = bookingApi, withSession, signal, worker, draft, saved, onSaved }) {
  if (saved && (saved.draft !== draft || saved.workerId !== worker.workerId)) {
    throw new Error('Start a new request to change the confirmed requirements.');
  }
  if (!saved) {
    const fields = requirements(draft, worker);
    const result = await withSession((token, s) => api.serviceRequest(token, s, fields), signal);
    signal.throwIfAborted();
    saved = { serviceRequestId: result.serviceRequestId, workerId: worker.workerId, draft: Object.freeze(draft) };
    onSaved(saved);
  }
  signal.throwIfAborted();
  return withSession((token, s) => api.invite(token, s, saved.serviceRequestId, saved.workerId), signal);
}

export function invitationFailure(error, saved) {
  const unknown = uncertain(error);
  const check = !!saved && (unknown || error.code === 'ACTIVE_BOOKING_EXISTS');
  const note = check ? 'Check My Bookings for request #' + saved.serviceRequestId + ' before retrying.'
    : unknown ? 'The request may have been saved. A lost request ID cannot be recovered. Starting a new request may leave an unused request.' : '';
  return { message: [bookingError(error), note].join(' '), check, lost: unknown && !saved };
}

export async function allBookings(withSession, signal, api = bookingApi) {
  const items = new Map();
  for (let page = 1; ; page++) {
    signal.throwIfAborted();
    const result = await withSession((token, s) => api.mine(token, s, page, 100), signal);
    signal.throwIfAborted();
    for (const item of result.items) items.set(item.bookingId, item);
    if (page >= result.pagination.totalPages) {
      if (items.size !== result.pagination.totalItems) throw new Error('Bookings changed while loading. Please retry.');
      return [...items.values()];
    }
  }
}

export async function checkRequest(withSession, signal, requestId, api = bookingApi) {
  const items = await allBookings(withSession, signal, api);
  const attempts = items.filter(item => item.serviceRequestId === requestId);
  return {
    attempts,
    canRetry: attempts.every(item => ['REJECTED', 'CANCELLED'].includes(item.status)),
  };
}

export function workerJobs(items) {
  return {
    pending: items.filter(item => item.status === 'REQUESTED' && item.assignmentStatus === 'INVITED'),
    upcoming: items.filter(item => item.status === 'ACCEPTED'),
    active: items.filter(item => ['IN_PROGRESS', 'COMPLETION_PENDING'].includes(item.status)),
    past: items.filter(item => ['COMPLETED', 'REJECTED', 'CANCELLED'].includes(item.status)),
    completed: items.filter(item => item.status === 'COMPLETED' && item.assignmentStatus === 'COMPLETED').length,
  };
}

// Keep the lock synchronous, including between clicks before React renders.
export function bookingSubmission(setBusy) {
  let active;
  return {
    cancel() {
      active?.abort();
      active = null;
    },
    async submit(operation, success, failure) {
      if (active) return;
      const controller = new AbortController();
      active = controller;
      setBusy(true);
      try {
        const result = await operation(controller.signal);
        if (!controller.signal.aborted) success(result);
      } catch (error) {
        if (!controller.signal.aborted && error.name !== 'AbortError') failure(error);
      } finally {
        if (active === controller) {
          active = null;
          setBusy(false);
        }
      }
    },
  };
}
