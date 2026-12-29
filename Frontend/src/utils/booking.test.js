import test from 'node:test';
import assert from 'node:assert/strict';
import { createBookingApi, bookingError } from './bookingApi.js';
import { createAuthSession } from './authSession.js';
import { AuthApiError } from './authApi.js';
import {
  requirements, quotation, reason, bookingActions, performAction, actionFailure, latestReport,
  allBookings, checkRequest, workerJobs, inviteWorker, invitationFailure, bookingSubmission,
} from './booking.js';
import { demoWorkers } from '../data/demoData.js';

const worker = {
  workerId: '9223372036854775807',
  skills: [
    { skillId: '31', category: { slug: 'home-services' } },
    { skillId: '32', category: { slug: 'agriculture' } },
  ],
};
const draft = {
  skillId: '31', description: ' Repair the kitchen pipe ', address: ' 12 River Road ',
  startDate: '2099-12-31', endDate: '2099-12-31', dailyStartTime: '08:00', dailyEndTime: '24:00',
  latitude: '0.000001', longitude: '-180', budgetAmount: '900.00',
};
const requestId = '9007199254740993';
const bookingId = '9007199254740994';
const assignmentId = '61';
const base = 'https://example.test/api/v1';
const approved = { quotationId: '101', status: 'APPROVED' };
const proposed = { quotationId: '102', status: 'PROPOSED' };
const rejected = { quotationId: '103', status: 'REJECTED' };
const report = { assignmentId, eventType: 'COMPLETION_REPORTED', eventId: '90' };

function detail(status = 'REQUESTED', quotations = []) {
  const assignmentStatus = {
    REQUESTED: 'INVITED', ACCEPTED: 'CONFIRMED', REJECTED: 'CANCELLED',
  }[status] ?? status;
  const responseStatus = { REQUESTED: 'PENDING', REJECTED: 'REJECTED' }[status] ?? 'ACCEPTED';
  return {
    bookingId, status, serviceRequest: { serviceRequestId: requestId, startAt: '2099-12-31T08:00:00+05:30' },
    assignments: [{
      assignmentId, workerId: worker.workerId, assignmentStatus, responseStatus, quotations,
      completion: { confirmationStatus: status === 'COMPLETION_PENDING' ? 'REPORTED' : 'DISPUTED' },
    }],
    events: [report, { ...report, eventId: '91' }, { ...report, assignmentId: null, eventId: '92' }],
  };
}

function mockApi() {
  const calls = [];
  const api = createBookingApi(base + '/', async (url, options) => {
    calls.push({ url, ...options });
    if (url.endsWith('/service-requests')) return Response.json({ serviceRequestId: requestId }, { status: 201 });
    if (url.includes('/mine?')) return Response.json({ items: [], pagination: { totalItems: 0, totalPages: 0 } });
    return Response.json(detail());
  });
  return { api, calls };
}

const withSession = (operation, signal) => operation('token', signal);
const signal = () => new AbortController().signal;

test('all eleven routes send bearer auth, exact paths and contract bodies, including empty objects', async () => {
  const { api, calls } = mockApi();
  const s = signal();
  const options = { reason: '  unavailable  ', notes: ' done ', amount: '850', details: ' parts ' };
  const path = '/bookings/' + bookingId;
  const assignment = path + '/assignments/' + assignmentId;
  const values = requirements(draft, worker);
  await api.serviceRequest('token', s, values);
  await api.invite('token', s, requestId, worker.workerId);
  await api.mine('token', s, 2, 20);
  assert.equal((await api.detail('token', s, bookingId)).bookingId, bookingId);
  for (const action of ['accept', 'reject', 'quote', 'approve', 'decline', 'start', 'complete', 'confirm', 'dispute', 'cancel', 'retry']) {
    await performAction(api, 'token', s, detail('ACCEPTED', [approved, proposed]), action, options);
  }
  const expected = [
    ['/service-requests', values],
    ['/bookings', { serviceRequestId: requestId, workerId: worker.workerId }],
    ['/bookings/mine?page=2&pageSize=20'],
    [path],
    [assignment + '/respond', { decision: 'ACCEPT' }],
    [assignment + '/respond', { decision: 'REJECT', reason: 'unavailable' }],
    [assignment + '/quotations', { amount: 850, details: 'parts', replacesQuotationId: '102' }],
    ['/quotations/102/respond', { decision: 'APPROVE' }],
    ['/quotations/102/respond', { decision: 'REJECT' }],
    [assignment + '/start', {}],
    [assignment + '/complete', { completionNotes: 'done' }],
    [assignment + '/completion/respond', { decision: 'CONFIRM', reportEventId: '91' }],
    [assignment + '/completion/respond', { decision: 'DISPUTE', reportEventId: '91', reason: 'unavailable' }],
    [path + '/cancel', { reason: 'unavailable' }],
    ['/bookings', { serviceRequestId: requestId, workerId: worker.workerId }],
  ];
  assert.equal(calls.length, expected.length);
  expected.forEach(([url, body], i) => {
    const call = calls[i];
    assert.equal(call.url, base + url);
    assert.equal(call.method, body ? 'POST' : 'GET');
    assert.equal(call.headers.Authorization, 'Bearer token');
    assert.equal(call.cache, 'no-store');
    assert.equal(call.headers['Content-Type'], body ? 'application/json' : undefined);
    assert.deepEqual(call.body && JSON.parse(call.body), body);
  });
  assert.match(calls[0].body, /"latitude":0\.000001/);
  assert.match(calls[0].body, /"budgetAmount":900\.00/);
  assert.match(calls[6].body, /"amount":850\.00/);
});

test('malformed IDs, demo workers and invalid pagination never reach fetch', () => {
  const { api, calls } = mockApi();
  for (const id of [1, '01', '0', '-1', '9223372036854775808', '../mine', null]) {
    assert.throws(() => api.detail('token', signal(), id));
    assert.throws(() => api.invite('token', signal(), requestId, id));
  }
  for (const demo of demoWorkers) assert.throws(() => requirements(draft, demo));
  for (const page of [0, '1', 1.5, 2147483648]) assert.throws(() => api.mine('token', signal(), page));
  assert.throws(() => api.mine('token', signal(), 1, 101));
  assert.equal(calls.length, 0);
});

test('IST boundaries include midnight rollover at year end and leap day', () => {
  const result = requirements(draft, worker);
  assert.deepEqual(result, {
    skillId: '31', workType: 'HOME_SERVICE', workersRequired: 1, description: 'Repair the kitchen pipe',
    address: '12 River Road', startAt: '2099-12-31T08:00:00+05:30', endAt: '2100-01-01T00:00:00+05:30',
    dailyStartTime: '08:00', dailyEndTime: '24:00', budgetAmount: 900, latitude: 0.000001, longitude: -180,
  });
  const leap = requirements({ ...draft, skillId: '32', startDate: '2096-02-28', endDate: '2096-02-29' }, worker);
  assert.equal(leap.endAt, '2096-03-01T00:00:00+05:30');
  assert.equal(leap.workType, 'AGRICULTURAL');
  assert.equal(requirements({ ...draft, dailyEndTime: '18:30' }, worker).endAt, '2099-12-31T18:30:00+05:30');
  assert.throws(() => requirements(draft, worker, Date.parse(result.startAt)));
});

test('invalid dates, times, skills, text and coordinate pairs fail before the first POST', () => {
  for (const invalid of [
    { startDate: '2099-02-29' }, { endDate: '2099-12-30' }, { endDate: '2100-02-29' },
    { dailyStartTime: '24:00' }, { dailyEndTime: '08:00' }, { dailyEndTime: '24:01' },
    { dailyEndTime: '09:30:10' }, { skillId: '999' }, { description: 'short' }, { address: '   ' },
    { description: 'x'.repeat(4001) }, { address: 'x'.repeat(501) }, { address: 'Sample\0' },
    { latitude: '' }, { longitude: '' }, { latitude: '90.000001' }, { longitude: '-180.000001' },
    { latitude: '0.0000001' }, { longitude: '3.0000000' }, { latitude: '1e-6' },
  ]) assert.throws(() => requirements({ ...draft, ...invalid }, worker), JSON.stringify(invalid));
  const optional = requirements({ ...draft, budgetAmount: '', latitude: '', longitude: '' }, worker);
  assert.deepEqual([optional.budgetAmount, optional.latitude, optional.longitude], [null, null, null]);
});

test('money is required for quotations and respects both range and original precision', () => {
  for (const amount of ['1.000', '1e2', '-0.01', '10000000000', 'NaN', '1,000', '  ', '0.001']) {
    assert.throws(() => quotation({ amount }, null));
    assert.throws(() => requirements({ ...draft, budgetAmount: amount }, worker));
  }
  assert.throws(() => quotation({ amount: '' }, null));
  assert.throws(() => quotation({ amount: '1' }, undefined));
  assert.throws(() => quotation({ amount: '1', details: 'a'.repeat(2001) }, null));
  assert.deepEqual(quotation({ amount: '0', details: '  ' }, null), { amount: 0, details: null, replacesQuotationId: null });
  assert.equal(quotation({ amount: '9999999999.99' }, '123').amount, 9999999999.99);
});

test('rejection, dispute and cancellation require trimmed reasons with Unicode length limits', () => {
  for (const value of ['', '  ', 'a'.repeat(1001), 'bad\0', '\ud800']) {
    for (const action of ['reject', 'dispute', 'cancel']) {
      assert.throws(() => performAction({}, 'token', signal(), detail(), action, { reason: value }), /Reason/);
    }
  }
  assert.equal(reason('  ' + '🌱'.repeat(1000) + ' ').reason, '🌱'.repeat(1000));
  assert.throws(() => performAction({}, 'token', signal(), detail(), 'complete', { notes: 'x'.repeat(2001) }), /Notes/);
});

test('customer and worker actions require matching booking, assignment and response states', () => {
  const cases = [
    ['REQUESTED', [], ['cancel'], ['accept', 'reject']],
    ['ACCEPTED', [], ['cancel'], ['quote', 'cancel']],
    ['ACCEPTED', [proposed], ['approve', 'decline', 'cancel'], ['cancel']],
    ['ACCEPTED', [approved], ['cancel'], ['quote', 'start', 'cancel']],
    ['ACCEPTED', [approved, proposed], ['approve', 'decline', 'cancel'], ['start', 'cancel']],
    ['ACCEPTED', [rejected], ['cancel'], ['quote', 'cancel']],
    ['IN_PROGRESS', [], ['cancel'], ['cancel']],
    ['IN_PROGRESS', [approved], ['cancel'], ['quote', 'complete', 'cancel']],
    ['IN_PROGRESS', [approved, proposed], ['approve', 'decline', 'cancel'], ['cancel']],
    ['IN_PROGRESS', [approved, rejected], ['cancel'], ['quote', 'complete', 'cancel']],
    ['COMPLETION_PENDING', [approved], ['confirm', 'dispute'], []],
    ['COMPLETED', [approved], [], []],
    ['REJECTED', [], ['retry'], []],
    ['CANCELLED', [], ['retry'], []],
  ];
  for (const [state, quotes, customer, worker] of cases) {
    const data = detail(state, quotes);
    assert.deepEqual(bookingActions(data, 'CUSTOMER'), customer, state);
    assert.deepEqual(bookingActions(data, 'WORKER'), worker, state);
    assert.deepEqual(bookingActions(data, 'ADMIN'), []);
  }
  const bad = detail('ACCEPTED', [approved]);
  bad.assignments[0].responseStatus = 'PENDING';
  assert.deepEqual(bookingActions(bad, 'WORKER'), []);
  assert.deepEqual(bookingActions(detail('CANCELLED'), 'CUSTOMER', Date.parse('2100-01-01')), []);
});

test('the latest rejected revision is the predecessor while the approved price stays active', async () => {
  const { api, calls } = mockApi();
  for (const quotes of [[], [approved, rejected]]) {
    await performAction(api, 'token', signal(), detail('ACCEPTED', quotes), 'quote', { amount: '500' });
  }
  assert.deepEqual(calls.map(call => JSON.parse(call.body).replacesQuotationId), [null, '103']);
  assert.equal(approved.status, 'APPROVED');
});

test('only the latest assignment report is actionable and STALE_REPORT forces a new decision', () => {
  const data = detail('COMPLETION_PENDING');
  assert.equal(latestReport(data.events, assignmentId).eventId, '91');
  data.events = [data.events.at(-1)];
  assert.deepEqual(bookingActions(data, 'CUSTOMER'), []);
  const error = new AuthApiError('Report changed.', 409, 'STALE_REPORT');
  assert.equal(actionFailure(error).refresh, true);
  assert.match(actionFailure(error).message, /latest report.*choose again/);
  assert.equal(actionFailure(new AuthApiError('Unavailable', 409, 'WORKER_UNAVAILABLE')).refresh, true);
});

test('failed invitation preserves the request ID, retries only the second POST and rejects edited requirements', async () => {
  const { api, calls } = mockApi();
  const invite = api.invite;
  let saved;
  api.invite = async (...args) => {
    await invite(...args);
    throw new AuthApiError('Unavailable', 409, 'WORKER_UNAVAILABLE');
  };
  const send = fields => inviteWorker({ api, worker, withSession, signal: signal(), draft: fields, saved,
    onSaved: value => { saved = value; } });
  await assert.rejects(send(draft), /Unavailable/);
  assert.equal(saved.serviceRequestId, requestId);
  await assert.rejects(send({ ...draft, address: 'Changed address' }), /new request/);
  api.invite = invite;
  await send(draft);
  assert.deepEqual(calls.map(call => call.url), [base + '/service-requests', base + '/bookings', base + '/bookings']);
  assert.equal(calls[1].body, calls[2].body);
  saved = null;
  await send({ ...draft, address: 'Changed address' });
  assert.equal(calls[3].url, base + '/service-requests');
});

test('uncertain writes distinguish lost request IDs from invitations requiring history checks', async () => {
  for (const failAt of ['serviceRequest', 'invite']) {
    const { api, calls } = mockApi();
    let saved;
    const original = api[failAt];
    api[failAt] = async (...args) => {
      await original(...args);
      throw new AuthApiError('Lost response');
    };
    await assert.rejects(inviteWorker({ api, worker, withSession, signal: signal(), draft,
      onSaved: value => { saved = value; } }), error => {
      const failure = invitationFailure(error, saved);
      if (failAt === 'invite') {
        assert.equal(failure.check, true);
        assert.match(failure.message, new RegExp('My Bookings.*' + requestId));
      } else {
        assert.equal(failure.lost, true);
        assert.match(failure.message, /cannot be recovered/);
      }
      return true;
    });
    assert.equal(calls.length, failAt === 'invite' ? 2 : 1);
  }
});

test('worker counts span all pages and reject incomplete results during page shifts', async () => {
  const pages = [];
  const api = { mine(token, s, page, size) {
    pages.push([page, size]);
    const items = page === 1
      ? Array.from({ length: 100 }, (_, i) => ({ bookingId: String(i + 1), status: 'COMPLETED', assignmentStatus: 'COMPLETED' }))
      : [{ bookingId: '101', status: 'REQUESTED', assignmentStatus: 'INVITED' },
        { bookingId: '102', status: 'ACCEPTED' }, { bookingId: '103', status: 'COMPLETION_PENDING' }];
    return { items, pagination: { totalPages: 2, totalItems: 103 } };
  } };
  const jobs = workerJobs(await allBookings(withSession, signal(), api));
  assert.deepEqual(pages, [[1, 100], [2, 100]]);
  assert.deepEqual([jobs.completed, jobs.pending.length, jobs.upcoming.length, jobs.active.length], [100, 1, 1, 1]);
  const shifted = { mine: () => ({ items: [{ bookingId: '1' }], pagination: { totalPages: 2, totalItems: 2 } }) };
  await assert.rejects(allBookings(withSession, signal(), shifted), /changed/);
});

test('submission lock prevents duplicates and ignores late results after cancellation', async () => {
  const states = [];
  const submission = bookingSubmission(value => states.push(value));
  let finish;
  let calls = 0;
  const operation = () => {
    calls++;
    return new Promise(resolve => { finish = resolve; });
  };
  const notify = () => states.push('result');
  const pending = submission.submit(operation, notify, notify);
  await submission.submit(operation, notify, notify);
  assert.equal(calls, 1);
  submission.cancel();
  finish(detail());
  await pending;
  assert.deepEqual(states, [true]);
  await submission.submit(async () => detail(), notify, notify);
  assert.deepEqual(states, [true, true, 'result', false]);
});

test('outdated GET responses are ignored even when the fetcher resolves after abort', async () => {
  const controller = new AbortController();
  const api = createBookingApi(base, async () => {
    controller.abort();
    return Response.json(detail());
  });
  await assert.rejects(api.detail('token', controller.signal, bookingId), { name: 'AbortError' });
});

async function sessionFixture() {
  let account = '1';
  const accessToken = 'header.' + Buffer.from(JSON.stringify({ exp: 2000000000 })).toString('base64url') + '.signature';
  const session = createAuthSession({
    storage: { getItem: () => accessToken }, schedule: () => 1, cancel: () => {}, now: () => 1900000000000,
    api: {
      currentAccount: async () => ({ id: account, fullName: 'Customer', role: 'CUSTOMER', accountStatus: 'ACTIVE' }),
      authenticate: async () => ({ tokenType: 'Bearer', accessToken }),
    },
  });
  await session.start();
  return { session, switchAccount: () => { account = '2'; return session.authenticate('login'); } };
}

test('booking auth invalidates 401 and inactive 403 only, and surfaces backend field issues', async () => {
  for (const [status, code, expected] of [
    [401, 'UNAUTHORIZED', 'signedOut'], [403, 'ACCOUNT_INACTIVE', 'signedOut'],
    [403, 'FORBIDDEN', 'signedIn'], [400, 'VALIDATION_ERROR', 'signedIn'],
  ]) {
    const { session } = await sessionFixture();
    const api = createBookingApi(base, async () => Response.json({
      error: { code, message: 'Failed', details: [{ field: 'reason', code: 'REQUIRED' }] },
    }, { status }));
    await assert.rejects(session.withSession(api.mine), error => bookingError(error) === 'Failed reason required');
    assert.equal(session.getSnapshot().status, expected);
  }
});

test('logout and account changes suppress late results and prevent a second POST', async () => {
  for (const change of ['logout', 'switch']) {
    const { session, switchAccount } = await sessionFixture();
    let finish;
    let invited = false;
    const api = {
      serviceRequest: () => new Promise(resolve => { finish = resolve; }),
      invite: () => { invited = true; },
    };
    const pending = inviteWorker({ api, worker, withSession: session.withSession, signal: signal(), draft,
      onSaved: () => assert.fail('Stale request ID') });
    if (change === 'logout') session.logout();
    else await switchAccount();
    finish({ serviceRequestId: requestId });
    await assert.rejects(pending, { name: 'AbortError' });
    assert.equal(invited, false);
  }
});

test('uncertain invitation recovery searches every page by exact serviceRequestId without replaying a POST', async () => {
  const attempts = [
    { bookingId: '1', serviceRequestId: requestId, status: 'CANCELLED' },
    { bookingId: '2', serviceRequestId: '9007199254740992', status: 'REQUESTED' },
    { bookingId: '3', serviceRequestId: requestId, status: 'REQUESTED' },
  ];
  const api = { mine: (token, s, page) => ({
    items: [attempts[page - 1]], pagination: { totalPages: 3, totalItems: 3 },
  }) };
  const result = await checkRequest(withSession, signal(), requestId, api);
  assert.deepEqual(result.attempts, [attempts[0], attempts[2]]);
  assert.equal(result.canRetry, false);
  attempts[2].status = 'COMPLETED';
  assert.equal((await checkRequest(withSession, signal(), requestId, api)).canRetry, false);
  attempts[2].status = 'REJECTED';
  assert.equal((await checkRequest(withSession, signal(), requestId, api)).canRetry, true);
});

test('failed history loads never substitute demo records or partial counts', async () => {
  const api = { mine: (token, s, page) => {
    if (page === 2) throw new AuthApiError('Network unavailable');
    return { items: [{ bookingId }], pagination: { totalPages: 2, totalItems: 2 } };
  } };
  await assert.rejects(allBookings(withSession, signal(), api), /Network unavailable/);
  await assert.rejects(checkRequest(withSession, signal(), requestId, api), /Network unavailable/);
});

test('a late invitation response cannot select a booking in another account', async () => {
  const { session, switchAccount } = await sessionFixture();
  let finish;
  const pending = session.withSession(() => new Promise(resolve => { finish = resolve; }));
  await switchAccount();
  finish(detail());
  await assert.rejects(pending, { name: 'AbortError' });
  assert.equal(session.getSnapshot().user.id, '2');
});
