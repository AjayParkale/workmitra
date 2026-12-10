import { useEffect, useState } from 'react';

export default function useRequest(load, delay = 0) {
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState(null);

  useEffect(() => {
    if (!load) {
      setResult(null);
      return;
    }
    const request = new AbortController();
    const timer = setTimeout(async () => {
      try {
        const data = await load(request.signal);
        if (!request.signal.aborted) setResult({ load, attempt, data });
      } catch (error) {
        if (!request.signal.aborted && error.name !== 'AbortError') setResult({ load, attempt, error });
      }
    }, delay);
    return () => {
      clearTimeout(timer);
      request.abort();
    };
  }, [load, delay, attempt]);

  const current = result && result.load === load && result.attempt === attempt ? result : null;
  return { data: current?.data, error: current?.error, loading: !!load && !current,
    retry: () => setAttempt((value) => value + 1) };
}
