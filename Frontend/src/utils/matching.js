/**
 * Frontend-only matching simulation.
 *
 * In the final project, Spring Boot will call Gemini to understand the
 * requirement and calculate worker rankings using trusted database values.
 */

// We check the more specific agricultural terms before general repair terms.
const CATEGORY_KEYWORDS = [
  { category: 'Harvesting', pattern: /harvest|crop cutting|reap/ },
  { category: 'Sowing', pattern: /sow|seed|planting/ },
  { category: 'Weeding', pattern: /weed|farm clean|unwanted plant/ },
  { category: 'Plumbing', pattern: /leak|tap|pipe|plumb|water supply/ },
  { category: 'Electrical', pattern: /wire|electric|switch|fan|light|socket/ },
  { category: 'Cleaning', pattern: /clean|wash|mop|dust/ },
  { category: 'Painting', pattern: /paint|wall|colour|color/ },
];

const NUMBER_WORDS = {
  one: 1,
  two: 2,
  three: 3,
  four: 4,
  five: 5,
};

/** Convert a natural-language request into sample structured fields. */
export function interpretRequirement(input) {
  const description = String(input || '').toLowerCase();

  const matchedCategory = CATEGORY_KEYWORDS.find((item) =>
    item.pattern.test(description)
  );
  const category = matchedCategory?.category ?? 'Repair';

  const workerMatch = description.match(
    /\b(\d{1,2})\s*(?:people|persons|workers|labourers|laborers)\b/
  );
  const durationMatch = description.match(
    /\b(\d{1,2}|one|two|three|four|five)\s*days?\b/
  );

  const requestedWorkers = workerMatch ? Number(workerMatch[1]) : 1;
  const workersRequired = Math.min(20, Math.max(1, requestedWorkers));

  const rawDuration = durationMatch?.[1];
  const days = rawDuration ? NUMBER_WORDS[rawDuration] || Number(rawDuration) : null;
  const duration = days ? `${days} day(s)` : 'Not specified';

  return { category, workersRequired, duration };
}

/** Choose workers who satisfy the search filters. */
function matchesFilters(worker, filters) {
  const {
    category = 'All',
    query = '',
    verifiedOnly = false,
    includeNew = true,
    maxPrice = 2000,
  } = filters;

  const searchText = [worker.name, worker.category, ...worker.skills]
    .join(' ')
    .toLowerCase();
  const requestedText = query.toLowerCase().trim();

  const correctCategory = category === 'All' || worker.category === category;
  const correctSearchText = !requestedText || searchText.includes(requestedText);
  const acceptableVerification = !verifiedOnly || worker.verified;
  const acceptableExperience = includeNew || !worker.newcomer;
  const withinBudget = worker.price <= Number(maxPrice);

  return (
    correctCategory &&
    correctSearchText &&
    acceptableVerification &&
    acceptableExperience &&
    withinBudget
  );
}

/** Sort the matching workers according to the selected option. */
function sortWorkers(workers, sort) {
  if (sort === 'price') {
    workers.sort((first, second) => first.price - second.price);
  } else if (sort === 'rating') {
    workers.sort((first, second) => (second.rating ?? -1) - (first.rating ?? -1));
  } else if (sort === 'distance') {
    workers.sort((first, second) => first.dist - second.dist);
  } else {
    // A new worker does NOT start with a zero reputation score.
    // 3.8 is only a neutral DEMO value for sorting workers without reviews.
    workers.sort(
      (first, second) =>
        Number(second.verified) - Number(first.verified) ||
        (second.rating ?? 3.8) - (first.rating ?? 3.8) ||
        first.dist - second.dist
    );
  }
}

/** Give a qualified verified newcomer visibility in the first few results. */
function giveNewWorkerAChance(workers) {
  const newcomerIndex = workers.findIndex(
    (worker) => worker.newcomer && worker.verified
  );

  if (newcomerIndex > 3) {
    const [newcomer] = workers.splice(newcomerIndex, 1);
    workers.splice(Math.min(3, workers.length), 0, newcomer);
  }
}

/** Filter, sort and apply the new-worker opportunity rule. */
export function filterAndRankWorkers(workers, filters) {
  const { sort = 'recommended', includeNew = true } = filters;

  const matchingWorkers = workers.filter((worker) => matchesFilters(worker, filters));
  sortWorkers(matchingWorkers, sort);

  if (sort === 'recommended' && includeNew) {
    giveNewWorkerAChance(matchingWorkers);
  }

  return matchingWorkers;
}
