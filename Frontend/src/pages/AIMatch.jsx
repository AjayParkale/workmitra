import React, { useState } from 'react';
import { serviceCategories } from '../data/demoData.js';
import { interpretRequirement } from '../utils/matching.js';

function ExampleAnalysis() {
  return (
    <aside className="panel ai-side">
      <span className="pill ai-side-badge">✦ WHY AI HELPS</span>
      <h2 className="ai-side-title">No technical terms needed.</h2>
      <p>
        Even when customers don't know whether they need a plumber, electrician or farm
        labourer, they can simply describe the task.
      </p>

      <div className="ai-preview">
        <div className="ai-example-heading">● EXAMPLE ANALYSIS</div>
        <div className="ai-example-quote">
          “I need 5 workers for harvesting for two days.”
        </div>
        <div className="ai-preview-grid">
          <div><small>CATEGORY</small><strong>🌾 Agriculture</strong></div>
          <div><small>SERVICE</small><strong>Harvesting</strong></div>
          <div><small>TEAM REQUIRED</small><strong>5 workers</strong></div>
          <div><small>DURATION</small><strong>2 days</strong></div>
        </div>
      </div>
    </aside>
  );
}

export default function AIMatch({ text, setText, result, setResult, onBrowse, onDemoRequest, notify }) {
  const [location, setLocation] = useState('Pune, Maharashtra');
  const [date, setDate] = useState('');
  const [confirmedCategory, setConfirmedCategory] = useState('');

  function handleAnalyze(event) {
    event.preventDefault();
    const description = text.trim();

    if (description.length < 8) {
      notify('Please describe your work in a little more detail.');
      return;
    }

    // Temporary keyword logic; Gemini will run through Spring Boot later.
    const analysis = interpretRequirement(description);
    setResult(analysis);
    setConfirmedCategory(analysis.category);
  }

  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">AI requirement assistant · Demo</div>
          <h1>Describe your problem. We find the skill.</h1>
          <p>Try the interaction planned for our Gemini-powered service matching.</p>
        </div>

        <div className="ai-grid">
          <div className="panel ai-panel">
            <h2>What do you need done?</h2>
            <p>
              Write a sentence in your own words. You can correct the category if
              the AI suggestion isn't right.
            </p>

            <form onSubmit={handleAnalyze}>
              <div className="form-field">
                <label className="label" htmlFor="ai-text">Your work requirement *</label>
                <textarea
                  className="textarea"
                  id="ai-text"
                  required
                  minLength={8}
                  value={text}
                  onChange={(event) => {
                    setText(event.target.value);
                    setResult(null);
                  }}
                  placeholder="For example: I need 5 people for harvesting my field for 2 days..."
                />
              </div>

              <div className="form-grid">
                <div>
                  <label className="label" htmlFor="ai-location">Location</label>
                  <input
                    className="input"
                    id="ai-location"
                    value={location}
                    onChange={(event) => setLocation(event.target.value)}
                  />
                </div>
                <div>
                  <label className="label" htmlFor="ai-date">Preferred date (optional)</label>
                  <input
                    className="input"
                    id="ai-date"
                    type="date"
                    value={date}
                    onChange={(event) => setDate(event.target.value)}
                  />
                </div>
              </div>

              <button className="btn wide" type="submit">
                ✨ Understand my requirement →
              </button>
            </form>

            {result && (
              <div className="ai-summary" aria-live="polite">
                <h3>✦ Suggested requirements</h3>
                <p>
                  <strong>Suggested category:</strong> {result.category}<br />
                  <strong>Workers required:</strong> {result.workersRequired}<br />
                  <strong>Duration:</strong> {result.duration}<br />
                  <span className="muted">Confirm these details before searching.</span>
                </p>

                <label className="label confirmation-label" htmlFor="ai-correction">
                  Confirm or change the category
                </label>
                <select
                  className="select"
                  id="ai-correction"
                  value={confirmedCategory || result.category}
                  onChange={(event) => setConfirmedCategory(event.target.value)}
                >
                  {serviceCategories.map((service) => (
                    <option key={service.name} value={service.name}>{service.name}</option>
                  ))}
                </select>

                <button
                  className="btn wide"
                  type="button"
                  onClick={() => onDemoRequest(confirmedCategory || result.category)}
                >
                  Try a demo work request →
                </button>
              </div>
            )}

            <button className="btn secondary wide" type="button" onClick={onBrowse}>Open live worker directory</button>
            <div className="ai-explanation">
              ℹ️ <strong>Prototype mode:</strong> This preview uses simple keyword matching.
              The production frontend will call Gemini through Spring Boot; manual category
              selection will remain available.
            </div>
          </div>

          <ExampleAnalysis />
        </div>
      </div>
    </section>
  );
}
