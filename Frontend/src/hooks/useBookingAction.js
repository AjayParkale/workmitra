import { useLayoutEffect, useState } from 'react';
import { bookingSubmission } from '../utils/booking.js';

export default function useBookingAction() {
  const [busy, setBusy] = useState(false);
  const [submission] = useState(() => bookingSubmission(setBusy));
  useLayoutEffect(() => submission.cancel, [submission]);
  return { busy, submit: submission.submit };
}
