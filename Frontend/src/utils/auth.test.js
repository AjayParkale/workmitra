import assert from 'node:assert/strict';
import test from 'node:test';
import { AuthApiError, createAuthApi } from './authApi.js';
import { DASHBOARD_ROLES, validateAuthForm } from './authValidation.js';
import { createAuthSession, TOKEN_KEY, tokenExpiry } from './authSession.js';

const NOW = 1900000000000;
const WORKER = { fullName: 'Example Worker', role: 'WORKER', accountStatus: 'ACTIVE' };
const VALID_FIELDS = {
  fullName: ' Demo Worker ',
  email: ' Worker+demo@Example.Test ',
  phone: '+91-9876543210',
  password: ' test password ',
  city: ' Pune ',
  area: ' Kothrud ',
};

function jwt(exp, role = 'CUSTOMER') {
  return ['header', Buffer.from(JSON.stringify({ exp, role })).toString('base64url'), 'signature'].join('.');
}

function fixture(api, savedToken) {
  let time = NOW;
  let timer;
  const storage = new Map(savedToken ? [[TOKEN_KEY, savedToken]] : []);
  const session = createAuthSession({
    api,
    now: () => time,
    schedule(callback, delay) {
      timer = { callback, scheduledAt: time + delay };
      return timer;
    },
    cancel(id) {
      if (id === timer) timer = null;
    },
    storage: {
      getItem: (key) => storage.get(key),
      setItem: (key, value) => storage.set(key, value),
      removeItem: (key) => storage.delete(key),
    },
  });

  return {
    session,
    storage,
    advance(ms) {
      time += ms;
      if (timer && timer.scheduledAt <= time) timer.callback();
    },
  };
}

test('signup normalizes contact fields and sends locations only for workers', () => {
  const worker = validateAuthForm(VALID_FIELDS, 'register', 'WORKER');
  assert.deepEqual(worker, {
    fields: {
      email: 'worker+demo@example.test',
      password: VALID_FIELDS.password,
      fullName: 'Demo Worker',
      phone: '+919876543210',
      city: 'Pune',
      area: 'Kothrud',
    },
    errors: {},
  });

  const customer = validateAuthForm(VALID_FIELDS, 'register', 'CUSTOMER');
  assert.deepEqual(Object.keys(customer.fields).sort(), ['email', 'fullName', 'password', 'phone']);
  const login = validateAuthForm(VALID_FIELDS, 'login', 'WORKER');
  assert.deepEqual(login.fields, { email: 'worker+demo@example.test', password: VALID_FIELDS.password });
});

test('Indian mobile validation accepts only the documented variants', () => {
  for (const phone of ['9876543210', '09876543210', '919876543210', '+91 9876543210', '91-9876543210']) {
    const result = validateAuthForm({ ...VALID_FIELDS, phone }, 'register', 'CUSTOMER');
    assert.equal(result.fields.phone, '+919876543210', phone);
    assert.deepEqual(result.errors, {}, phone);
  }
  for (const phone of ['+44 9876543210', '00919876543210', '98765 43210', '9876543210x1', '5876543210', '+91  9876543210', '९८७६५४३२१०']) {
    assert.ok(validateAuthForm({ ...VALID_FIELDS, phone }, 'register', 'CUSTOMER').errors.phone, phone);
  }
});

test('password bounds use code points and UTF-8 bytes without modifying input', () => {
  function passwordError(password) {
    return validateAuthForm({ ...VALID_FIELDS, password }, 'login').errors.password;
  }
  assert.ok(passwordError('💡'.repeat(11)));
  assert.equal(passwordError('💡'.repeat(12)), undefined);
  assert.equal(passwordError('é'.repeat(36)), undefined);
  assert.ok(passwordError('é'.repeat(37)).includes('72 UTF-8 bytes'));
  assert.ok(passwordError('x'.repeat(73)));
});

test('signup enforces trimmed name and location limits and email grammar', () => {
  const valid = validateAuthForm({
    ...VALID_FIELDS, fullName: '🐝'.repeat(120), city: 'x'.repeat(120), area: 'x'.repeat(160),
  }, 'register', 'WORKER');
  assert.deepEqual(valid.errors, {});
  const invalid = validateAuthForm({
    ...VALID_FIELDS, fullName: ' A ', city: 'x'.repeat(121), area: 'x\0', email: 'a..b@example.test',
  }, 'register', 'WORKER');
  assert.deepEqual(Object.keys(invalid.errors).sort(), ['area', 'city', 'email', 'fullName']);
  for (const email of ['a@example', 'a@-example.test', 'a@exam@ple.test', `${'a'.repeat(65)}@example.test`]) {
    assert.ok(validateAuthForm({ ...VALID_FIELDS, email }, 'login').errors.email, email);
  }
});

test('API uses all four contract routes and sends a bearer token only to users/me', async () => {
  const calls = [];
  const api = createAuthApi('https://api.example.test/api/v1/', async (url, options) => {
    calls.push({ url, ...options });
    return Response.json({});
  });
  const fields = { email: 'demo@example.test', password: 'example-password' };
  await api.authenticate('register', 'CUSTOMER', { ...fields, fullName: 'A B', phone: '+919876543210' });
  await api.authenticate('register', 'WORKER', { ...fields, fullName: 'A B', phone: '+919876543210', city: 'Pune', area: 'Central' });
  await api.authenticate('login', undefined, fields);
  await api.currentAccount('signed-token');

  assert.deepEqual(calls.map(({ url }) => new URL(url).pathname), [
    '/api/v1/auth/register/customer', '/api/v1/auth/register/worker', '/api/v1/auth/login', '/api/v1/users/me',
  ]);
  assert.deepEqual(calls.map(({ method }) => method), ['POST', 'POST', 'POST', 'GET']);
  assert.deepEqual(JSON.parse(calls[2].body), fields);
  assert.equal(calls[2].headers.Authorization, undefined);
  assert.equal(calls[3].headers.Authorization, 'Bearer signed-token');
});

test('API exposes the backend error contract and handles unreachable or unhealthy services', async () => {
  for (const [status, code] of [[400, 'VALIDATION_ERROR'], [401, 'INVALID_CREDENTIALS'], [403, 'FORBIDDEN'], [409, 'ACCOUNT_CONFLICT']]) {
    const details = status === 400 ? [{ field: 'email', code: 'INVALID_VALUE' }] : [];
    const error = { code, message: 'Server message', details };
    const api = createAuthApi(undefined, async () => Response.json({ error }, { status }));
    await assert.rejects(api.authenticate('login', null, {}), { ...error, status });
  }
  const offline = createAuthApi(undefined, async () => { throw new TypeError('Failed to fetch'); });
  await assert.rejects(offline.currentAccount('token'), /could not reach/i);
  const unavailable = createAuthApi(undefined, async () => new Response('<h1>Bad Gateway</h1>', { status: 502 }));
  await assert.rejects(unavailable.currentAccount('token'), /unavailable/i);
});

test('restored tokens require users/me verification and JWT role does not control dashboard access', async () => {
  const token = jwt(NOW / 1000 + 60, 'ADMIN');
  let finishVerification;
  const { session } = fixture({
    currentAccount: () => new Promise((resolve) => { finishVerification = resolve; }),
  }, token);
  const checking = session.start();
  assert.deepEqual(session.getSnapshot(), { status: 'checking', user: null, message: '' });
  finishVerification(WORKER);
  await checking;
  assert.equal(session.getSnapshot().user.role, DASHBOARD_ROLES.worker);
  assert.notEqual(session.getSnapshot().user.role, DASHBOARD_ROLES.admin);
});

test('offline restore retains the token and retry can restore the session', async () => {
  const token = jwt(NOW / 1000 + 60);
  let attempts = 0;
  const { session, storage } = fixture({
    currentAccount: async (suppliedToken) => {
      assert.equal(suppliedToken, token);
      if (++attempts === 1) throw new AuthApiError('Network unavailable');
      return WORKER;
    },
  }, token);
  await session.start();
  assert.deepEqual(session.getSnapshot(), { status: 'retry', user: null, message: 'Network unavailable' });
  assert.equal(storage.get(TOKEN_KEY), token);
  await session.retry();
  assert.equal(session.getSnapshot().status, 'signedIn');
  assert.equal(attempts, 2);
});

test('401 and inactive-account 403 clear the session, while a permission 403 retains the token', async () => {
  for (const [status, code, expected] of [
    [401, 'UNAUTHORIZED', 'signedOut'],
    [403, 'ACCOUNT_INACTIVE', 'signedOut'],
    [403, 'FORBIDDEN', 'retry'],
  ]) {
    const token = jwt(NOW / 1000 + 60);
    const { session, storage } = fixture({
      currentAccount: async () => { throw new AuthApiError('Denied', status, code); },
    }, token);
    await session.start();
    assert.equal(session.getSnapshot().status, expected);
    assert.equal(storage.get(TOKEN_KEY), expected === 'retry' ? token : undefined);
  }
});

test('session expiry clears a verified JWT even without an API call', async () => {
  const token = jwt(NOW / 1000 + 60);
  let calls = 0;
  const { session, storage, advance } = fixture({
    currentAccount: async () => { calls++; return WORKER; },
  }, token);
  await session.start();
  advance(59999);
  assert.equal(session.getSnapshot().status, 'signedIn');
  advance(1);
  assert.equal(session.getSnapshot().status, 'signedOut');
  assert.match(session.getSnapshot().message, /expired/);
  assert.equal(storage.has(TOKEN_KEY), false);
  assert.equal(calls, 1);
});

test('already expired and malformed stored tokens never reach users/me', async () => {
  assert.equal(tokenExpiry(jwt(NOW / 1000)), NOW);
  assert.equal(tokenExpiry(jwt('1900000000')), null);
  assert.equal(tokenExpiry('malformed'), null);
  for (const token of ['malformed', jwt(NOW / 1000)]) {
    let called = false;
    const { session, storage } = fixture({ currentAccount: () => { called = true; } }, token);
    await session.start();
    assert.equal(called, false);
    assert.equal(session.getSnapshot().status, 'signedOut');
    assert.equal(storage.has(TOKEN_KEY), false);
  }
});

test('parallel submissions send one request and verify the resulting credentials', async () => {
  let resolveAuth;
  let calls = 0;
  const token = jwt(NOW / 1000 + 60);
  const { session, storage } = fixture({
    authenticate: () => { calls++; return new Promise((resolve) => { resolveAuth = resolve; }); },
    currentAccount: async (value) => {
      assert.equal(value, token);
      return WORKER;
    },
  });
  const first = session.authenticate('register', 'WORKER', VALID_FIELDS);
  assert.equal(await session.authenticate('register', 'WORKER', VALID_FIELDS), null);
  assert.equal(calls, 1);
  resolveAuth({ accessToken: token, tokenType: 'Bearer' });
  assert.deepEqual(await first, WORKER);
  assert.equal(storage.get(TOKEN_KEY), token);
  session.logout();
  assert.equal(storage.has(TOKEN_KEY), false);
  assert.equal(session.getSnapshot().user, null);
});

test('logout prevents an in-flight account check from restoring the session', async () => {
  let finishVerification;
  const { session, storage } = fixture({
    currentAccount: () => new Promise((resolve) => { finishVerification = resolve; }),
  }, jwt(NOW / 1000 + 60));
  const checking = session.start();
  session.logout();
  finishVerification(WORKER);
  assert.equal(await checking, null);
  assert.equal(session.getSnapshot().status, 'signedOut');
  assert.equal(storage.has(TOKEN_KEY), false);
});
