export const INITIAL_FILTERS = { q: '', categoryId: '', skillId: '', city: '', area: '', verifiedOnly: false };

export function catalogCategories(skills) {
  return [...new Map(skills.map(({ category }) => [category.categoryId, category])).values()];
}

export function categorySkills(skills, categoryId) {
  return categoryId ? skills.filter(({ category }) => category.categoryId === categoryId) : skills;
}

export function changeWorkerFilter(filters, field, value, skills) {
  const next = { ...filters, [field]: value, page: 1 };
  if (field === 'categoryId' && !categorySkills(skills, value).some(({ skillId }) => skillId === next.skillId)) {
    next.skillId = '';
  }
  return next;
}

const FARM_SKILLS = new Set(['harvesting', 'sowing', 'weeding']);

export function serviceFilter(name, skills) {
  const normalized = name.toLowerCase();
  const slug = FARM_SKILLS.has(normalized) ? 'agriculture' : 'home-services';
  const entry = skills.find((skill) => skill.category.slug === slug && skill.name.toLowerCase() === normalized);
  return entry ? { categoryId: entry.category.categoryId, skillId: entry.skillId } : null;
}

export function verificationLabel(status) {
  return { UNVERIFIED: 'Unverified', PENDING: 'Verification pending', VERIFIED: 'Verified', REJECTED: 'Rejected' }[status];
}

export function rateLabel({ rateAmount, rateUnit, currencyCode }) {
  if (rateAmount == null) return 'Rate not specified';
  const amount = new Intl.NumberFormat('en-IN', { style: 'currency', currency: currencyCode }).format(rateAmount);
  return `${amount} / ${{ HOUR: 'hour', DAY: 'day', JOB: 'job' }[rateUnit]}`;
}

export function initials(name) {
  return name.trim().split(/\s+/u).slice(0, 2).map((word) => [...word][0]).join('').toUpperCase();
}
