import React, { useMemo, useState } from 'react';
import WorkerCard from '../components/workers/WorkerCard.jsx';
import WorkerFilters from '../components/workers/WorkerFilters.jsx';
import { filterAndRankWorkers } from '../utils/matching.js';

const INITIAL_FILTERS = {
  query: '',
  verifiedOnly: false,
  includeNew: true,
  maxPrice: 2000,
  sort: 'recommended',
};

/** Search page: filter demo profiles and open profile / booking dialogs. */
export default function Workers({ workers, category, setCategory, onProfile, onBook, navigate, notify }) {
  const [filters, setFilters] = useState(INITIAL_FILTERS);
  const [mobileFilters, setMobileFilters] = useState(false);

  const results = useMemo(() => {
    return filterAndRankWorkers(workers, { ...filters, category });
  }, [workers, filters, category]);

  function updateFilter(field, value) {
    if (field === 'category') {
      setCategory(value);
    } else {
      setFilters((current) => ({ ...current, [field]: value }));
    }
  }

  function resetFilters() {
    setCategory('All');
    setFilters(INITIAL_FILTERS);
  }

  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">Local worker directory</div>
          <h1>Find the right person for the job</h1>
          <p>Browse sample worker profiles, or let AI help you narrow down your search.</p>
        </div>

        <div className="search-strip">
          <input
            className="input"
            aria-label="Search workers by name or skill"
            placeholder="🔎  Search for plumber, electrician, harvester..."
            type="search"
            value={filters.query}
            onChange={(event) => updateFilter('query', event.target.value)}
          />
          <button
            className="btn secondary"
            type="button"
            onClick={() => notify('Location selection will connect to maps later.')}
          >
            📍 Pune ▾
          </button>
          <button
            className="btn secondary mobile-only"
            type="button"
            onClick={() => setMobileFilters((open) => !open)}
            aria-expanded={mobileFilters}
          >
            ☷ Filters
          </button>
          <button className="btn" type="button" onClick={() => navigate('ai')}>
            ✨ AI Match
          </button>
        </div>

        <div className="search-layout">
          <WorkerFilters
            filters={{ ...filters, category }}
            onChange={updateFilter}
            onReset={resetFilters}
            expanded={mobileFilters}
          />

          <div>
            <div className="result-toolbar">
              <div>
                <b>{results.length} sample worker{results.length === 1 ? '' : 's'} found</b>
                <p className="result-description">Example profiles for exploring the planned design.</p>
              </div>
              <span className="pill teal">✓ Skill-based recommendations</span>
            </div>

            <div className="results-list">
              {results.length > 0 ? (
                results.map((worker) => (
                  <WorkerCard
                    key={worker.id}
                    worker={worker}
                    onProfile={onProfile}
                    onBook={onBook}
                  />
                ))
              ) : (
                <div className="panel empty-state">
                  <div className="empty-search-icon">🔎</div>
                  <h3>No matching workers</h3>
                  <p>Try adjusting the category, maximum price, or verification filters.</p>
                  <button className="btn secondary" type="button" onClick={resetFilters}>
                    Clear filters
                  </button>
                </div>
              )}
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
