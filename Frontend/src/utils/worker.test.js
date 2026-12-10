import assert from 'node:assert/strict';
import test from 'node:test';
import { createAuthSession, TOKEN_KEY } from './authSession.js';
import { createWorkerApi, workerErrorMessage } from './workerApi.js';
import { catalogCategories, categorySkills, changeWorkerFilter, rateLabel, serviceFilter } from './workerDiscovery.js';
import { inactiveSelection, profileDraft, profileFieldErrors, validateWorkerProfile } from './workerProfile.js';

const plumbing = { skillId: '9223372036854775807', name: 'Plumbing',
  category: { categoryId: '8', name: 'Home Services', slug: 'home-services' } };
const cleaning = { skillId: '31', name: 'Cleaning', category: plumbing.category };
const sowing = { skillId: '4', name: 'Sowing',
  category: { categoryId: '10', name: 'Agriculture', slug: 'agriculture' } };
const catalog = [plumbing, cleaning, sowing];
const profile = {
  workerId: '43', userId: '158', fullName: 'Example Worker', verificationStatus: 'PENDING', currencyCode: 'INR',
  bio: null, experienceYears: 0, rateAmount: null, rateUnit: null, city: 'Pune', area: 'Kothrud',
  latitude: null, longitude: null, serviceRadiusKm: 10, skillIds: [], inactiveSkillIds: [],
};

test('worker API uses all five routes, encodes filters once and sends JWT only for owner reads and saves', async () => {
  const calls = [];
  const api = createWorkerApi('https://example.test/api/v1/', async (url, options) => {
    calls.push({ url: new URL(url), ...options });
    return Response.json(profile);
  });
  const { payload } = validateWorkerProfile(profileDraft(profile), catalog);
  await api.skills({ page: 2, pageSize: 100, categoryId: '8', q: 'ignored' });
  await api.workers({ page: 1, q: '  %_& plumbing ', city: '  ', area: ' Central ', categoryId: '',
    skillId: plumbing.skillId, verifiedOnly: false, token: 'ignore' });
  await api.worker(plumbing.skillId);
  await api.owner('owner-token');
  await api.saveOwner('owner-token', payload);
  assert.deepEqual(calls.map(({ url }) => url.pathname), ['/api/v1/skills', '/api/v1/workers',
    `/api/v1/workers/${plumbing.skillId}`, '/api/v1/workers/me', '/api/v1/workers/me']);
  assert.deepEqual(calls.map(({ method }) => method), ['GET', 'GET', 'GET', 'GET', 'PUT']);
  assert.deepEqual([...calls[0].url.searchParams], [['page', '2'], ['pageSize', '100'], ['categoryId', '8']]);
  assert.deepEqual([...calls[1].url.searchParams], [['page', '1'], ['q', '%_& plumbing'],
    ['skillId', plumbing.skillId], ['area', 'Central'], ['verifiedOnly', 'false']]);
  assert.deepEqual(calls.map(({ headers }) => headers.Authorization),
    [undefined, undefined, undefined, 'Bearer owner-token', 'Bearer owner-token']);
  assert.deepEqual(calls.slice(2).map(({ url }) => url.search), ['', '', '']);
  assert.deepEqual(JSON.parse(calls[4].body), payload);
  assert.equal(calls[4].headers['Content-Type'], 'application/json');
  for (const id of [43, '01', '9223372036854775808', 'me']) {
    assert.throws(() => api.worker(id), { status: 400 });
    assert.throws(() => api.workers({ skillId: id }), { status: 400 });
  }
});

test('catalog follows every page and supplies string IDs to category and service selectors', async () => {
  const pages = [[plumbing], [cleaning], [sowing]];
  const calls = [];
  const api = createWorkerApi('https://example.test/api/v1', async (url) => {
    const page = Number(new URL(url).searchParams.get('page'));
    calls.push(page);
    return Response.json({ items: pages[page - 1], pagination: { totalPages: pages.length } });
  });
  const all = await api.catalog();
  assert.deepEqual(calls, [1, 2, 3]);
  assert.deepEqual(all, catalog);
  assert.deepEqual(catalogCategories(all), [plumbing.category, sowing.category]);
  assert.deepEqual(serviceFilter('Plumbing', all), { categoryId: '8', skillId: plumbing.skillId });
  assert.deepEqual(serviceFilter('Sowing', all), { categoryId: '10', skillId: '4' });
  assert.equal(serviceFilter('Weeding', all), null);
});

test('changing category clears only incompatible skill filters and resets the page', () => {
  const filters = { categoryId: '', skillId: plumbing.skillId, page: 3, city: 'Pune' };
  assert.deepEqual(categorySkills(catalog, '8'), [plumbing, cleaning]);
  assert.deepEqual(changeWorkerFilter(filters, 'categoryId', '8', catalog),
    { ...filters, categoryId: '8', page: 1 });
  assert.deepEqual(changeWorkerFilter(filters, 'categoryId', '10', catalog),
    { ...filters, categoryId: '10', skillId: '', page: 1 });
  assert.deepEqual(changeWorkerFilter(filters, 'q', 'plumbing', catalog),
    { ...filters, q: 'plumbing', page: 1 });
  assert.deepEqual(changeWorkerFilter({ ...filters, categoryId: '8' }, 'categoryId', '', catalog),
    { ...filters, page: 1 });
});

test('public detail exposes the 404 without replacing the response with demo data', async () => {
  const api = createWorkerApi(undefined, async () => Response.json({
    error: { code: 'WORKER_NOT_FOUND', message: 'Worker profile not found.', details: [] },
  }, { status: 404 }));
  await assert.rejects(api.worker('43'), (error) => error.status === 404 && error.code === 'WORKER_NOT_FOUND' &&
    workerErrorMessage(error) === 'This worker profile could not be found.');
});

test('profile validation sends exactly ten editable fields with numbers, string IDs and nullable pairs', () => {
  const { payload, errors } = validateWorkerProfile(profileDraft(profile), catalog);
  assert.deepEqual(errors, {});
  assert.deepEqual(payload, { bio: null, experienceYears: 0, rateAmount: null, rateUnit: null,
    city: 'Pune', area: 'Kothrud', latitude: null, longitude: null, serviceRadiusKm: 10, skillIds: [] });
  const filled = validateWorkerProfile({
    ...profileDraft(profile), bio: 'Repairs taps', city: ' Pune ', area: ' Kothrud ', experienceYears: '80',
    rateAmount: '9999999999.99', rateUnit: 'JOB', latitude: '-0.000001', longitude: '180.000000',
    serviceRadiusKm: '200.00', skillIds: [plumbing.skillId, plumbing.skillId],
  }, catalog);
  assert.deepEqual(filled, {
    errors: {},
    payload: { bio: 'Repairs taps', experienceYears: 80, rateAmount: 9999999999.99, rateUnit: 'JOB',
      city: 'Pune', area: 'Kothrud', latitude: -0.000001, longitude: 180, serviceRadiusKm: 200,
      skillIds: [plumbing.skillId] },
  });
  assert.match(JSON.stringify(filled.payload), /"latitude":-0\.000001,/);
});

test('profile validation rejects missing required numbers, invalid precision, notation, ranges and text', () => {
  const draft = profileDraft(profile);
  for (const [field, value] of [
    ['experienceYears', ''], ['experienceYears', '2.0'], ['experienceYears', '81'], ['experienceYears', '1e1'],
    ['serviceRadiusKm', ''], ['serviceRadiusKm', '1e2'], ['serviceRadiusKm', '1.000'], ['serviceRadiusKm', '0'],
    ['serviceRadiusKm', '200.01'], ['rateAmount', '10.000'], ['rateAmount', '1e2'], ['rateAmount', '10000000000'],
    ['latitude', '0.0000001'], ['longitude', '181'], ['latitude', '-91'], ['rateUnit', 'VISIT'],
    ['bio', '🛠'.repeat(2001)], ['city', '   '], ['area', 'bad\0text'],
  ]) {
    const result = validateWorkerProfile({ ...draft, [field]: value }, catalog);
    assert.ok(result.errors[field], `${field}: ${value.slice(0, 30)}`);
    assert.equal(result.payload, null);
  }
  const halfPairs = validateWorkerProfile({ ...draft, rateAmount: '1', longitude: '0' }, catalog);
  assert.deepEqual(Object.keys(halfPairs.errors).sort(), ['latitude', 'rateUnit']);
});

test('inactive links are visible in the draft and must be removed or replaced', () => {
  const current = { ...profile, skillIds: ['999', plumbing.skillId], inactiveSkillIds: [plumbing.skillId] };
  const draft = profileDraft(current);
  assert.deepEqual(draft.skillIds, current.skillIds);
  assert.deepEqual(inactiveSelection(draft.skillIds, current.inactiveSkillIds, catalog), ['999', plumbing.skillId]);
  for (const skillIds of [draft.skillIds, [plumbing.skillId], ['999'], [31], ['031']]) {
    assert.ok(validateWorkerProfile({ ...draft, skillIds }, catalog, current.inactiveSkillIds).errors.skillIds);
  }
  assert.ok(validateWorkerProfile({ ...draft, skillIds: [cleaning.skillId] }, undefined).errors.skillIds);
  assert.deepEqual(validateWorkerProfile({ ...draft, skillIds: [cleaning.skillId] }, catalog,
    current.inactiveSkillIds).payload.skillIds, [cleaning.skillId]);
  assert.deepEqual(validateWorkerProfile({ ...draft, skillIds: [] }, catalog, current.inactiveSkillIds).payload.skillIds, []);
});

test('profile field errors map backend issues and rate labels reflect all contract units', () => {
  assert.deepEqual(profileFieldErrors({ status: 400, details: [
    { field: 'experienceYears', code: 'REQUIRED' }, { field: null, code: 'INVALID_JSON' },
  ] }), { experienceYears: 'This field is required.', form: 'The server could not read this profile.' });
  assert.equal(rateLabel(profile), 'Rate not specified');
  for (const unit of ['HOUR', 'DAY', 'JOB']) {
    assert.ok(rateLabel({ ...profile, rateAmount: 500, rateUnit: unit }).endsWith(` / ${unit.toLowerCase()}`));
  }
});

function sessionFixture() {
  const saved = new Map();
  const token = (id) => `header.${Buffer.from(JSON.stringify({ exp: 2000, sub: id })).toString('base64url')}.signature`;
  const session = createAuthSession({
    storage: { getItem: (key) => saved.get(key), setItem: (key, value) => saved.set(key, value),
      removeItem: (key) => saved.delete(key) },
    api: {
      authenticate: async (_mode, _role, { id }) => ({ accessToken: token(id), tokenType: 'Bearer' }),
      currentAccount: async (value) => ({ id: JSON.parse(atob(value.split('.')[1])).sub,
        fullName: 'Example Worker', role: 'WORKER', accountStatus: 'ACTIVE' }),
    },
    now: () => 1000,
    schedule() {},
    cancel() {},
  });
  return { session, saved, login: (id) => session.authenticate('login', null, { id }), token };
}

test('owner requests clear the session on 401 and inactive 403 only', async () => {
  for (const [status, code] of [[401, 'UNAUTHORIZED'], [403, 'ACCOUNT_INACTIVE'], [403, 'FORBIDDEN']]) {
    const { session, login, saved, token } = sessionFixture();
    await login('1');
    const api = createWorkerApi(undefined, async (_url, request) => {
      assert.equal(request.headers.Authorization, `Bearer ${token('1')}`);
      return Response.json({ error: { code, message: 'Denied', details: [] } }, { status });
    });
    await assert.rejects(session.withSession(api.owner), { status, code });
    assert.equal(session.getSnapshot().status, code === 'FORBIDDEN' ? 'signedIn' : 'signedOut');
    assert.equal(saved.has(TOKEN_KEY), code === 'FORBIDDEN');
  }
});

test('stale owner responses and errors cannot update or log out a new session', async () => {
  for (const status of [200, 401, 403]) {
    const { session, login, saved, token } = sessionFixture();
    await login('1');
    let finish;
    const api = createWorkerApi(undefined, () => new Promise((resolve) => { finish = resolve; }));
    const request = session.withSession(api.owner);
    session.logout();
    assert.equal(session.getSnapshot().user, null);
    await login('2');
    finish(Response.json(status === 200 ? profile : { error: { code: 'ACCOUNT_INACTIVE' } }, { status }));
    await assert.rejects(request, { name: 'AbortError' });
    assert.equal(session.getSnapshot().user.id, '2');
    assert.equal(saved.get(TOKEN_KEY), token('2'));
  }
});
