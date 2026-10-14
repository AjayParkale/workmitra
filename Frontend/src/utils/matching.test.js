import test from 'node:test';
import assert from 'node:assert/strict';
import { interpretRequirement, filterAndRankWorkers } from './matching.js';
import { demoWorkers } from '../data/demoData.js';

test('AI demo extracts plumbing category', () => {
  assert.equal(interpretRequirement('My tap is leaking').category, 'Plumbing');
});
test('AI demo extracts multiple farm workers and duration', () => {
  assert.deepEqual(interpretRequirement('I need 5 workers for harvesting for two days'), {
    category:'Harvesting', workersRequired:5, duration:'2 day(s)'
  });
});
test('new worker is not assigned a fabricated low rating', () => {
  const newWorker = demoWorkers.find(w => w.newcomer && w.verified);
  assert.equal(newWorker.rating, null);
  const matching = filterAndRankWorkers(demoWorkers,{category:'Plumbing'});
  assert(matching.some(w=>w.id===newWorker.id));
});
test('price and verification filters apply', () => {
  const result = filterAndRankWorkers(demoWorkers,{verifiedOnly:true,maxPrice:450});
  assert(result.every(w=>w.verified && w.price<=450));
});
