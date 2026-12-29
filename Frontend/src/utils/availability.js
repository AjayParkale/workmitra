const clock = /^(?:[01]\d|2[0-3]):[0-5]\d$/;
const offset = '+05:30';

function defaultShift(dayOfWeek) {
  return { dayOfWeek, startTime: '09:00', endTime: '18:00' };
}

export function schedulePreset(dayCount) {
  return Array.from({ length: dayCount }, (_, index) => defaultShift(index + 1));
}

export function toggleDay(slots, dayOfWeek) {
  if (slots.some((slot) => slot.dayOfWeek === dayOfWeek)) {
    return slots.filter((slot) => slot.dayOfWeek !== dayOfWeek);
  }
  return [...slots, defaultShift(dayOfWeek)];
}

export function copyToEnabledDays(slots, sourceDay) {
  const source = slots.filter((slot) => slot.dayOfWeek === sourceDay);
  if (!source.length) return slots;
  const enabled = new Set(slots.map((slot) => slot.dayOfWeek));
  return Array.from(enabled).flatMap((dayOfWeek) => {
    if (dayOfWeek === sourceDay) return source;
    return source.map(({ startTime, endTime }) => ({ dayOfWeek, startTime, endTime }));
  });
}

export function schedulePayload(draft) {
  const slots = draft.map(({ dayOfWeek, startTime, endTime }) => {
    if (!Number.isInteger(dayOfWeek) || dayOfWeek < 1 || dayOfWeek > 7 ||
        !clock.test(startTime) || !(clock.test(endTime) || endTime === '24:00') ||
        startTime >= endTime) {
      throw new Error('Each shift must start before it ends on the same day.');
    }
    return { dayOfWeek, startTime, endTime };
  });
  slots.sort((a, b) => a.dayOfWeek - b.dayOfWeek || a.startTime.localeCompare(b.startTime));
  for (let i = 1; i < slots.length; i++) {
    const previous = slots[i - 1];
    if (previous.dayOfWeek === slots[i].dayOfWeek && previous.endTime > slots[i].startTime) {
      throw new Error('Shifts on the same day cannot overlap.');
    }
  }
  return { slots };
}

export function timestamp(value) {
  const [date, time, extra] = value.split('T');
  const calendar = new Date(date);
  if (extra !== undefined || !/^\d{4}-\d{2}-\d{2}$/.test(date) || !clock.test(time) ||
      date.startsWith('0000') || !Number.isFinite(calendar.getTime()) || calendar.toISOString().slice(0, 10) !== date) {
    throw new Error('Enter a valid date and time.');
  }
  return `${value}:00${offset}`;
}

export function nextMidnight(date) {
  const next = new Date(date);
  next.setUTCDate(next.getUTCDate() + 1);
  return `${next.toISOString().split('T')[0]}T00:00`;
}

export function timeOffPayload({ fullDay, date, start, end, reason = '' }, now = Date.now()) {
  const startAt = timestamp(fullDay ? `${date}T00:00` : start);
  if (fullDay) {
    // A date-only ISO string is parsed at UTC midnight, independent of the browser zone.
    end = nextMidnight(date);
  }
  const endAt = timestamp(end);
  if (Date.parse(endAt) <= Date.parse(startAt) || Date.parse(endAt) <= now) {
    throw new Error('Time off must end after the start and in the future.');
  }
  const trimmed = reason.trim();
  if ([...trimmed].length > 500) throw new Error('Reason must be at most 500 characters.');
  return { startAt, endAt, reason: trimmed || null };
}

export function availabilityError(error) {
  if (error.status === 409 && error.code === 'TIME_OFF_CONFLICT') {
    return 'This period overlaps existing time off. Choose a different range.';
  }
  const issues = error.details?.map(({ field, code }) =>
    [field, code.replaceAll('_', ' ').toLowerCase()].filter(Boolean).join(' '));
  return [error.message, ...(issues ?? [])].join(' ');
}
