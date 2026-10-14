import React from 'react';
import { serviceCategories } from '../../data/demoData.js';

/** All worker search filters in one place. */
export default function WorkerFilters({ filters, onChange, onReset, expanded }) {
  return (
    <aside className={`filters panel ${expanded ? 'visible' : ''}`}>
      <div className="filter-heading">
        <strong>☷ &nbsp; Filters</strong>
        <button className="reset-button" type="button" onClick={onReset}>
          Reset
        </button>
      </div>

      <div className="filter-group">
        <label className="label" htmlFor="category-filter">Service category</label>
        <select
          className="select"
          id="category-filter"
          value={filters.category}
          onChange={(event) => onChange('category', event.target.value)}
        >
          <option value="All">All services</option>
          {serviceCategories.map((service) => (
            <option key={service.name} value={service.name}>{service.name}</option>
          ))}
        </select>
      </div>

      <div className="filter-group">
        <span className="label">Worker status</span>
        <label className="filter-check">
          <input
            type="checkbox"
            checked={filters.verifiedOnly}
            onChange={(event) => onChange('verifiedOnly', event.target.checked)}
          />
          Verified profiles only
        </label>
        <label className="filter-check">
          <input
            type="checkbox"
            checked={filters.includeNew}
            onChange={(event) => onChange('includeNew', event.target.checked)}
          />
          Include new workers
        </label>
      </div>

      <div className="filter-group">
        <label className="label" htmlFor="price-range">Maximum starting rate</label>
        <input
          className="price-slider"
          id="price-range"
          type="range"
          min="200"
          max="2000"
          step="100"
          value={filters.maxPrice}
          onChange={(event) => onChange('maxPrice', Number(event.target.value))}
        />
        <div className="range-labels">
          <span>₹200</span>
          <strong className="text-teal">₹{filters.maxPrice.toLocaleString('en-IN')}</strong>
        </div>
      </div>

      <div className="filter-group">
        <label className="label" htmlFor="sort-workers">Sort results</label>
        <select
          className="select"
          id="sort-workers"
          value={filters.sort}
          onChange={(event) => onChange('sort', event.target.value)}
        >
          <option value="recommended">Recommended</option>
          <option value="price">Lowest price</option>
          <option value="rating">Highest rating</option>
          <option value="distance">Nearest</option>
        </select>
      </div>

      <div className="pill teal filter-help">✦ New workers are not given zero-star ratings.</div>
    </aside>
  );
}
