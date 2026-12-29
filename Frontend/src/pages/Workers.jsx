import React, { useCallback, useState } from 'react';
import WorkerCard from '../components/workers/WorkerCard.jsx';
import WorkerFilters from '../components/workers/WorkerFilters.jsx';
import useRequest from '../hooks/useRequest.js';
import { workerApi } from '../utils/workerApi.js';
import { changeWorkerFilter, INITIAL_FILTERS } from '../utils/workerDiscovery.js';

export default function Workers({ initialFilters, catalog, onProfile, onBook, navigate }) {
  const [filters, setFilters] = useState(() => ({ ...INITIAL_FILTERS, ...initialFilters, page: 1 }));
  const [delay, setDelay] = useState(0);
  const [mobileFilters, setMobileFilters] = useState(false);
  const load = useCallback((signal) => workerApi.workers(filters, signal), [filters]);
  const { data, error, loading, retry } = useRequest(load, delay);

  function updateFilter(field, value) {
    setDelay(['q', 'city', 'area'].includes(field) ? 300 : 0);
    setFilters((current) => changeWorkerFilter(current, field, value, catalog.data ?? []));
  }

  function resetFilters() {
    setDelay(0);
    setFilters({ ...INITIAL_FILTERS, page: 1 });
  }

  function goToPage(page) {
    setDelay(0);
    setFilters((current) => ({ ...current, page }));
  }

  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">Local worker directory</div>
          <h1>Find the right person for the job</h1>
          <p>Browse worker profiles by service, city, and area.</p>
        </div>
        <div className="search-strip">
          <input className="input" aria-label="Search workers by name, skill or category"
            placeholder="🔎  Search by name, skill or category…" type="search" maxLength={120} value={filters.q}
            onChange={(event) => updateFilter('q', event.target.value)} />
          <button className="btn secondary mobile-only" type="button"
            onClick={() => setMobileFilters((open) => !open)} aria-expanded={mobileFilters}>☷ Filters</button>
          <button className="btn" type="button" onClick={() => navigate('ai')}>✨ AI Match demo</button>
        </div>
        <div className="search-layout">
          <WorkerFilters filters={filters} catalog={catalog} onChange={updateFilter}
            onReset={resetFilters} expanded={mobileFilters} />
          <div className="results-list" aria-busy={loading}>
            {loading && <p role="status">Loading workers…</p>}
            {error && <div className="panel empty-state">
              <p role="alert">{error.message}</p>
              <button className="btn secondary" type="button" onClick={retry}>Retry</button>
            </div>}
            {data && (
              <>
                <div className="result-toolbar">
                  <b>{data.pagination.totalItems} {data.pagination.totalItems === 1 ? 'worker' : 'workers'} found</b>
                </div>
                {data.items.map((worker) => <WorkerCard key={worker.workerId} worker={worker} onProfile={onProfile} onBook={onBook} />)}
                {!data.items.length && <div className="panel empty-state">
                  <div className="empty-search-icon" aria-hidden="true">🔎</div>
                  <h3>{data.pagination.totalItems ? 'No workers on this page' : 'No matching workers'}</h3>
                  <button className="btn secondary" type="button" onClick={resetFilters}>Clear filters</button>
                </div>}
                {(data.pagination.totalPages > 1 || filters.page > 1) && (
                  <nav className="button-pair" aria-label="Worker results pages">
                    <button className="btn sm secondary" type="button" disabled={filters.page === 1}
                      onClick={() => goToPage(Math.max(1, Math.min(filters.page - 1, data.pagination.totalPages)))}>
                      Previous
                    </button>
                    <span>Page {filters.page}{data.pagination.totalPages > 0 && ` of ${data.pagination.totalPages}`}</span>
                    <button className="btn sm secondary" type="button" disabled={filters.page >= data.pagination.totalPages}
                      onClick={() => goToPage(filters.page + 1)}>Next</button>
                  </nav>
                )}
              </>
            )}
          </div>
        </div>
      </div>
    </section>
  );
}
