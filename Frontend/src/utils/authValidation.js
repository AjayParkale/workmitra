const ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
const LABEL = '[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?';
const EMAIL = new RegExp(`^${ATOM}(?:\\.${ATOM})*@${LABEL}(?:\\.${LABEL})+$`);
const MOBILE = /^(?:0|\+?91[ -]?)?([6-9][0-9]{9})$/;
const EDGE_WHITESPACE = /^\p{White_Space}+|(?<!\p{White_Space})\p{White_Space}+$/gu;
const UNPAIRED_SURROGATE = /[\uD800-\uDFFF]/u;
const encoder = new TextEncoder();

export const ROLE_LABELS = {
  CUSTOMER: 'Customer',
  WORKER: 'Worker',
  ADMIN: 'Admin',
};

export const DASHBOARD_ROLES = {
  bookings: 'CUSTOMER',
  worker: 'WORKER',
  admin: 'ADMIN',
};

function trimmed(value) {
  return value.replace(EDGE_WHITESPACE, '');
}

export function validateAuthForm(values, mode, role) {
  const email = trimmed(values.email).toLowerCase();
  const password = values.password;
  const fields = { email, password };
  const errors = {};

  if (!email) {
    errors.email = 'Enter your email address.';
  } else if (email.length > 254 || email.indexOf('@') > 64 || !EMAIL.test(email)) {
    errors.email = 'Enter a valid email address of up to 254 characters.';
  }

  if (Array.from(password).length < 12) {
    errors.password = 'Use at least 12 characters.';
  } else if (encoder.encode(password).length > 72) {
    errors.password = 'Use a password of at most 72 UTF-8 bytes.';
  } else if (UNPAIRED_SURROGATE.test(password)) {
    errors.password = 'Enter a valid password.';
  }

  if (mode === 'register') {
    const textFields = [['fullName', 'Full name', 2, 120]];
    if (role === 'WORKER') {
      textFields.push(['city', 'City', 1, 120], ['area', 'Area', 1, 160]);
    }
    for (const [field, label, min, max] of textFields) {
      const value = trimmed(values[field]);
      const length = Array.from(value).length;
      fields[field] = value;
      if (length < min || length > max || value.includes('\0') || UNPAIRED_SURROGATE.test(value)) {
        errors[field] = `${label} must contain ${min}–${max} characters.`;
      }
    }

    const mobile = MOBILE.exec(trimmed(values.phone));
    if (mobile) {
      fields.phone = `+91${mobile[1]}`;
    } else {
      errors.phone = 'Enter a valid Indian mobile number, such as +91 9876543210.';
    }
  }

  return { fields, errors };
}
