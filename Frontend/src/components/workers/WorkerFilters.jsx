import React from 'react';
import { catalogCategories, categorySkills } from '../../utils/workerDiscovery.js';

export default function WorkerFilters({ filters, catalog, onChange, onReset, expanded }) {
  const skills = catalog.data ?? [];
  return (
    <aside className={`filters panel ${expanded ? 'visible' : ''}`}>
      <div className="filter-heading">
        <strong>☷ &nbsp; Filters</strong>
        <button className="reset-button" type="button" onClick={onReset}>Reset</button>
      </div>
      {catalog.loading && <p role="status">Loading services…</p>}
      {catalog.error && <p role="alert">Could not load services. <button className="reset-button" type="button" onClick={catalog.retry}>Retry</button></p>}
      <div className="filter-group">
        <label className="label" htmlFor="category-filter">Service category</label>
        <select className="select" id="category-filter" value={filters.categoryId} disabled={!catalog.data}
          onChange={(event) => onChange('categoryId', event.target.value)}>
          <option value="">All categories</option>
          {catalogCategories(skills).map(({ categoryId, name }) => <option key={categoryId} value={categoryId}>{name}</option>)}
        </select>
      </div>
      <div className="filter-group">
        <label className="label" htmlFor="skill-filter">Skill</label>
        <select className="select" id="skill-filter" value={filters.skillId} disabled={!catalog.data}
          onChange={(event) => onChange('skillId', event.target.value)}>
          <option value="">All skills</option>
          {categorySkills(skills, filters.categoryId).map(({ skillId, name, category }) => (
            <option key={skillId} value={skillId}>{filters.categoryId ? name : `${name} · ${category.name}`}</option>
          ))}
        </select>
      </div>
      {['city', 'area'].map((field) => (
        <div className="filter-group" key={field}>
          <label className="label" htmlFor={`filter-${field}`}>{field === 'city' ? 'City' : 'Area'}</label>
          <input className="input" id={`filter-${field}`} value={filters[field]}
            maxLength={field === 'city' ? 120 : 160} onChange={(event) => onChange(field, event.target.value)} />
        </div>
      ))}
      <div className="filter-group">
        <label className="filter-check">
          <input type="checkbox" checked={filters.verifiedOnly}
            onChange={(event) => onChange('verifiedOnly', event.target.checked)} />
          Verified profiles only
        </label>
      </div>
    </aside>
  );
}
