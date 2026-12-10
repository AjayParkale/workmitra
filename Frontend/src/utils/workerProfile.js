import { isDatabaseId } from './workerApi.js';

export const RATE_UNITS = ['HOUR', 'DAY', 'JOB'];

export function profileDraft(profile) {
  const { skillIds, ...fields } = profile;
  return {
    bio: fields.bio ?? '', experienceYears: String(fields.experienceYears),
    rateAmount: fields.rateAmount == null ? '' : String(fields.rateAmount), rateUnit: fields.rateUnit ?? '',
    city: fields.city, area: fields.area, latitude: fields.latitude == null ? '' : String(fields.latitude),
    longitude: fields.longitude == null ? '' : String(fields.longitude),
    serviceRadiusKm: String(fields.serviceRadiusKm), skillIds: [...skillIds],
  };
}

export function inactiveSelection(skillIds, inactiveSkillIds, catalog) {
  const inactive = new Set(inactiveSkillIds);
  const active = catalog && new Set(catalog.map(({ skillId }) => skillId));
  return skillIds.filter((id) => inactive.has(id) || (active && !active.has(id)));
}

const trim = (text) => text.replace(/^\p{White_Space}+|\p{White_Space}+$/gu, '');
const invalidText = (text) => /[\u0000\p{Surrogate}]/u.test(text);

export function validateWorkerProfile(draft, catalog, inactiveSkillIds = []) {
  const errors = {};
  function text(field, min, max, shouldTrim) {
    const value = shouldTrim ? trim(draft[field]) : draft[field];
    const length = [...value].length;
    if (invalidText(value) || length < min || length > max) {
      errors[field] = `Enter ${min ? `${min}–${max}` : `up to ${max}`} valid characters.`;
    }
    return value;
  }

  function decimal(field, scale, min, max, required, inclusive = true) {
    const value = trim(draft[field]);
    if (!value) {
      if (required) errors[field] = 'This field is required.';
      return null;
    }
    const valid = scale === 0 ? /^[0-9]+$/.test(value) :
      /^-?[0-9]+(?:\.[0-9]+)?$/.test(value) && (value.split('.')[1]?.length ?? 0) <= scale;
    if (!valid) {
      errors[field] = scale === 0 ? 'Enter a whole number.' : `Use plain notation with at most ${scale} decimal places.`;
      return null;
    }
    const number = Number(value);
    if (number < min || number > max || (!inclusive && number === min)) {
      errors[field] = inclusive ? `Enter a value from ${min} to ${max}.` : `Enter a value above ${min} and up to ${max}.`;
    }
    return number;
  }

  function requirePair(first, second) {
    const firstBlank = !trim(draft[first]);
    const secondBlank = !trim(draft[second]);
    if (firstBlank !== secondBlank) errors[firstBlank ? first : second] = 'Provide both values or leave both blank.';
  }

  const bio = text('bio', 0, 2000, false) || null;
  const experienceYears = decimal('experienceYears', 0, 0, 80, true);
  const rateAmount = decimal('rateAmount', 2, 0, 9999999999.99, false, false);
  const rateUnit = draft.rateUnit || null;
  if (rateUnit && !RATE_UNITS.includes(rateUnit)) errors.rateUnit = 'Choose Hour, Day or Job.';
  requirePair('rateAmount', 'rateUnit');
  const city = text('city', 1, 120, true);
  const area = text('area', 1, 160, true);
  const latitude = decimal('latitude', 6, -90, 90, false);
  const longitude = decimal('longitude', 6, -180, 180, false);
  requirePair('latitude', 'longitude');
  const serviceRadiusKm = decimal('serviceRadiusKm', 2, 0, 200, true, false);
  const skillIds = [...new Set(draft.skillIds)];
  if (skillIds.some((id) => !isDatabaseId(id)) || inactiveSelection(skillIds, inactiveSkillIds, catalog).length) {
    errors.skillIds = 'Remove or replace inactive or unknown skills.';
  } else if (skillIds.length && !catalog) {
    errors.skillIds = 'Load the active skill catalog before saving selected skills.';
  }

  return {
    errors,
    payload: Object.keys(errors).length ? null : {
      bio, experienceYears, rateAmount, rateUnit, city, area, latitude, longitude, serviceRadiusKm, skillIds,
    },
  };
}

const ISSUE_MESSAGES = {
  REQUIRED: 'This field is required.',
  INVALID_TYPE: 'This field has an incorrect type.',
  INVALID_VALUE: 'The server rejected this value.',
  INVALID_JSON: 'The server could not read this profile.',
  UNEXPECTED_FIELD: 'The profile contains an unexpected field.',
};

export function profileFieldErrors(error) {
  if (error.status !== 400) return {};
  return Object.fromEntries((error.details ?? []).map(({ field, code }) => [
    field ?? 'form', field === 'skillIds' && code === 'INVALID_VALUE' ?
      'One or more skills are no longer valid. Check the refreshed catalog.' :
      ISSUE_MESSAGES[code] ?? 'The server rejected this field.',
  ]));
}
