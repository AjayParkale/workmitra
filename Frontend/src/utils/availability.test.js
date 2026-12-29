import test from 'node:test';
import assert from 'node:assert/strict';
import { createAvailabilityApi } from './availabilityApi.js';
import { availabilityError, copyToEnabledDays, schedulePayload, schedulePreset, timeOffPayload, toggleDay } from './availability.js';
import { createAuthSession, TOKEN_KEY } from './authSession.js';

const id = '9223372036854775807';
const shift = { dayOfWeek: 7, startTime: '20:00', endTime: '24:00' };
const period = { startAt: '2030-01-01T00:00:00+05:30', endAt: '2030-01-02T00:00:00+05:30', reason: null };

test('five owner routes use bearer authentication, exact bodies, string IDs and empty DELETE', async () => {
  const saved = { slots: [{ ...shift, scheduleId: id }] };
  const item = { ...period, timeOffId: id };
  const page = { items: [item], pagination: { page: 2, pageSize: 20, totalItems: 21, totalPages: 2 } };
  const calls = [];
  const api = createAvailabilityApi('https://example.test/api/v1/', async (url, options) => {
    calls.push([options.method, url, options.body]);
    assert.equal(options.headers.Authorization, 'Bearer token');
    assert.equal(options.cache, 'no-store');
    if (options.body) assert.equal(options.headers['Content-Type'], 'application/json');
    if (options.method === 'DELETE') {
      return { ok: true, status: 204, json: () => assert.fail('Unexpected JSON parsing') };
    }
    if (options.method === 'POST') return Response.json(item, { status: 201 });
    return Response.json(url.includes('schedules') ? saved : page);
  });
  assert.deepEqual(await api.schedules('token'), saved);
  assert.deepEqual(await api.replaceSchedule('token', schedulePayload(saved.slots)), saved);
  assert.deepEqual(await api.timeOff('token', 2), page);
  assert.deepEqual(await api.createTimeOff('token', period), item);
  assert.equal(await api.deleteTimeOff('token', id), undefined);
  const base = 'https://example.test/api/v1/workers/me';
  assert.deepEqual(calls, [
    ['GET', base + '/schedules', undefined],
    ['PUT', base + '/schedules', JSON.stringify({ slots: [shift] })],
    ['GET', base + '/time-off?page=2&pageSize=20', undefined],
    ['POST', base + '/time-off', JSON.stringify(period)],
    ['DELETE', base + '/time-off/' + id, undefined],
  ]);
});

test('presets replace the draft with Monday–Saturday, all days or an empty week', () => {
  const expected = [1, 2, 3, 4, 5, 6, 7].map((dayOfWeek) => ({
    dayOfWeek, startTime: '09:00', endTime: '18:00',
  }));
  assert.deepEqual(schedulePreset(6), expected.slice(0, 6));
  assert.deepEqual(schedulePreset(7), expected);
  assert.deepEqual(schedulePreset(0), []);
});

test('day toggles remove every shift for that day and restore one default shift', () => {
  const monday = { ...shift, dayOfWeek: 1 };
  const draft = [monday, shift, { ...shift, startTime: '09:00', endTime: '12:00' }];
  const disabled = toggleDay(draft, 7);
  assert.deepEqual(disabled, [monday]);
  assert.deepEqual(toggleDay(disabled, 7), [monday, { dayOfWeek: 7, startTime: '09:00', endTime: '18:00' }]);
  assert.equal(draft.length, 3);
});

test('copy replaces only enabled targets with independent shifts and preserves midnight', () => {
  const first = { dayOfWeek: 7, startTime: '09:00', endTime: '20:00' };
  const draft = [{ ...first, dayOfWeek: 2 }, { ...shift, dayOfWeek: 5 }, first, { ...shift, scheduleId: id }];
  const result = copyToEnabledDays(draft, 7);
  assert.deepEqual(schedulePayload(result).slots, [2, 5, 7].flatMap((dayOfWeek) => [
    { ...first, dayOfWeek }, { ...shift, dayOfWeek },
  ]));
  assert.equal(result[1].scheduleId, undefined);
  assert.equal(result[5].scheduleId, id);
  result[0].startTime = '08:00';
  assert.equal(result[2].startTime, '09:00');
  assert.equal(first.startTime, '09:00');
  assert.deepEqual(copyToEnabledDays(draft, 1), draft);
});

test('replace the entire week, stripping IDs and allowing adjacent slots and empty weeks', () => {
  const earlier = { ...shift, startTime: '00:00', endTime: '20:00' };
  const monday = { ...shift, dayOfWeek: 1 };
  assert.deepEqual(schedulePayload([{ ...shift, scheduleId: id }, earlier, monday]),
    { slots: [monday, earlier, shift] });
  assert.deepEqual(schedulePayload([]), { slots: [] });
});

test('reject duplicate, overlapping, reversed and invalid shifts', () => {
  assert.throws(() => schedulePayload([shift, shift]), /overlap/);
  assert.throws(() => schedulePayload([shift, { ...shift, startTime: '19:00', endTime: '20:01' }]), /overlap/);
  for (const change of [{ dayOfWeek: 8 }, { startTime: '24:00' }, { endTime: '24:01' },
    { endTime: '00:00' }, { endTime: '20:00' }, { startTime: '9:00' }, { endTime: '19:59' }]) {
    assert.throws(() => schedulePayload([{ ...shift, ...change }]));
  }
});

test('full days roll over month, year and leap day at fixed India midnight', () => {
  for (const [date, next] of [['2029-04-30', '2029-05-01'], ['2029-12-31', '2030-01-01'],
    ['2032-02-28', '2032-02-29'], ['2032-02-29', '2032-03-01']]) {
    assert.deepEqual(timeOffPayload({ fullDay: true, date }, 0), {
      startAt: date + 'T00:00:00+05:30', endAt: next + 'T00:00:00+05:30', reason: null,
    });
  }
  for (const date of ['2030-02-29', '2030-13-01', '']) {
    assert.throws(() => timeOffPayload({ fullDay: true, date }, 0), /valid date/);
  }
});

test('custom periods use +05:30, allow ongoing time off and require a future end', () => {
  const form = { start: '2030-01-01T00:00', end: '2030-01-02T00:00', reason: '  ' };
  const end = Date.parse(period.endAt);
  assert.deepEqual(timeOffPayload(form, end - 1), period);
  assert.throws(() => timeOffPayload(form, end));
  assert.throws(() => timeOffPayload({ ...form, end: form.start }, 0));
  assert.throws(() => timeOffPayload({ ...form, start: '2030-01-03T00:00' }, 0));
});

test('trim reasons before counting Unicode code points', () => {
  const form = { fullDay: true, date: '2030-01-01' };
  const reason = '🙂'.repeat(500);
  assert.equal(timeOffPayload({ ...form, reason: ' ' + reason + ' ' }, 0).reason, reason);
  assert.throws(() => timeOffPayload({ ...form, reason: reason + 'x' }, 0), /500/);
});

test('show time-off conflicts and field validation details', async () => {
  for (const [status, code, expected] of [[409, 'TIME_OFF_CONFLICT', /overlaps/],
    [400, 'VALIDATION_ERROR', /endAt invalid value/]]) {
    const api = createAvailabilityApi(undefined, async () => Response.json({
      error: { code, message: 'Invalid period', details: [{ field: 'endAt', code: 'INVALID_VALUE' }] },
    }, { status }));
    await assert.rejects(api.createTimeOff('token', period), (error) => {
      assert.match(availabilityError(error), expected);
      return true;
    });
  }
});

async function signedIn() {
  let accountId = 0;
  const storage = new Map();
  const session = createAuthSession({
    storage: { getItem: () => null, setItem: (key, value) => storage.set(key, value),
      removeItem: (key) => storage.delete(key) },
    api: {
      authenticate: async () => ({ accessToken: 'a.eyJleHAiOjIwMDB9.b', tokenType: 'Bearer' }),
      currentAccount: async () => ({ id: String(++accountId), fullName: 'Worker', role: 'WORKER', accountStatus: 'ACTIVE' }),
    },
    now: () => 1000, schedule() {}, cancel() {},
  });
  await session.authenticate();
  return { session, storage };
}

test('availability requests clear expired or inactive sessions and retain permission denials', async () => {
  for (const [status, code] of [[401, 'UNAUTHORIZED'], [403, 'ACCOUNT_INACTIVE'], [403, 'FORBIDDEN']]) {
    const { session, storage } = await signedIn();
    const api = createAvailabilityApi(undefined, async () => Response.json({ error: { code } }, { status }));
    await assert.rejects(session.withSession(api.schedules), { status, code });
    assert.equal(storage.has(TOKEN_KEY), code === 'FORBIDDEN');
    assert.equal(session.getSnapshot().status, code === 'FORBIDDEN' ? 'signedIn' : 'signedOut');
  }
});

test('late availability responses cannot expose data or invalidate a replacement session', async () => {
  for (const status of [200, 401]) {
    const { session } = await signedIn();
    let finish;
    const api = createAvailabilityApi(undefined, () => new Promise((resolve) => { finish = resolve; }));
    const pending = session.withSession(api.schedules);
    session.logout();
    await session.authenticate();
    finish(Response.json({ slots: [shift] }, { status }));
    await assert.rejects(pending, { name: 'AbortError' });
    assert.equal(session.getSnapshot().user.id, '2');
  }
});

test('aborted page requests ignore late results even when fetch ignores cancellation', async () => {
  const { session } = await signedIn();
  const controller = new AbortController();
  let finish;
  const api = createAvailabilityApi(undefined, (_, options) => {
    options.signal.addEventListener('abort', () => finish(Response.json({ items: [] })));
    return new Promise((resolve) => { finish = resolve; });
  });
  const pending = session.withSession((token, signal) => api.timeOff(token, 1, signal), controller.signal);
  controller.abort();
  await assert.rejects(pending, { name: 'AbortError' });
});
