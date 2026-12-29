import React from 'react';
import { serviceCategories } from '../data/demoData.js';
import { serviceFilter } from '../utils/workerDiscovery.js';

const EXAMPLE_REQUESTS = [
  { label: '🚰 Leaking tap', text: 'My bathroom tap is leaking' },
  { label: '🌾 Farm harvesting', text: 'I need 5 workers for harvesting for 2 days' },
  { label: '⚡ Switch repair', text: 'Need an electrician to fix a switch' },
];

const BENEFITS = [
  { icon: '✓', title: 'Worker verification' },
  { icon: '✦', title: 'AI matching demo' },
  { icon: '◎', title: 'Nearby service providers' },
  { icon: '☆', title: 'Fair chance for new workers' },
];

const HIRING_STEPS = [
  {
    number: '01',
    title: 'Tell us what you need',
    description: 'Write naturally, or choose a service category yourself. Confirm the details before searching.',
  },
  {
    number: '02',
    title: 'Compare suitable workers',
    description: 'Compare advertised skills, service areas, and rates in the live worker directory.',
  },
  {
    number: '03',
    title: 'Book and get it done',
    description: 'Request a worker, approve a quotation and confirm completion in My Bookings.',
  },
];

function MatchingPreview() {
  return (
    <div className="hero-visual" aria-label="Illustrative AI worker matching card">
      <div className="orbit" />
      <div className="float-coin coin-one" aria-hidden="true">⭐</div>
      <div className="float-coin coin-two" aria-hidden="true">🛠️</div>

      <div className="matching-card">
        <div className="match-top">
          <strong>✦ &nbsp;Smart matching preview</strong>
          <span className="pill">AI demo</span>
        </div>

        <div className="match-body">
          <div className="match-label">Your requirement</div>
          <div className="match-quote">“My bathroom tap is leaking.”</div>

          <div className="match-label">AI understood</div>
          <div className="extract">
            <span className="pill teal">✓ Plumbing</span>
            <span className="pill teal">✓ Tap repair</span>
            <span className="pill blue">1 worker</span>
          </div>

          <div className="match-label">Suggested local match</div>
          <div className="result-mini">
            <div className="avatar a1">RS</div>
            <div className="mini-worker">
              <strong>Rahul Sharma</strong>
              <div className="mini-meta">Plumber · 2.4 km away</div>
              <div className="mini-badges">
                <span className="pill green">✓ Verified</span>{' '}
                <span className="mini-rating">★ 4.8</span>
              </div>
            </div>
            <strong className="mini-fit">94% fit</strong>
          </div>

          <div className="mini-metric">
            <span>✦ Fair recommendations</span>
            <b>Skills · Distance · Availability</b>
          </div>
        </div>
      </div>
    </div>
  );
}

function HomeHero({ prompt, setPrompt, onFindMatch, notify }) {
  return (
    <div className="hero-bg">
      <div className="container hero">
        <div className="hero-copy">
          <div className="eyebrow">✦ &nbsp; AI matching demo</div>
          <h1>Good help is closer than you <span>think.</span></h1>
          <p className="hero-lead">
            Describe what you need in your own words. We'll help you discover skilled local
            workers for your home, business or farm.
          </p>

          <div className="quick-input">
            <label className="label" htmlFor="home-prompt">What work do you need help with?</label>
            <textarea
              id="home-prompt"
              value={prompt}
              onChange={(event) => setPrompt(event.target.value)}
              placeholder="e.g. My kitchen tap is leaking and I need a plumber tomorrow..."
            />
            <div className="quick-row">
              <button
                className="location-btn"
                type="button"
                onClick={() => notify('Location is set to Pune in this sample.')}
              >
                📍 Pune, Maharashtra ▾
              </button>
              <button className="btn" type="button" onClick={onFindMatch}>
                ✨ Try AI matching demo &nbsp; →
              </button>
            </div>
          </div>

          <div className="helper-chips">
            <span>Try:</span>
            {EXAMPLE_REQUESTS.map((example) => (
              <button
                key={example.text}
                className="helper-chip"
                type="button"
                onClick={() => setPrompt(example.text)}
              >
                {example.label}
              </button>
            ))}
          </div>
        </div>

        <MatchingPreview />
      </div>
    </div>
  );
}

function TrustStrip() {
  return (
    <div className="trust-strip">
      <div className="container trust-content">
        {BENEFITS.map((benefit) => (
          <div className="trust-item" key={benefit.title}>
            <span className="trust-icon">{benefit.icon}</span>
            <span>{benefit.title}</span>
          </div>
        ))}
      </div>
    </div>
  );
}

function ServiceGrid({ onService, navigate, catalog }) {
  return (
    <div className="container section">
      <div className="section-head">
        <div>
          <div className="eyebrow section-eyebrow">Explore services</div>
          <h2>One platform. Many skills.</h2>
          <p>Home essentials and agricultural work, all in one place.</p>
        </div>
        <button className="btn secondary" type="button" onClick={() => navigate('workers')}>
          Browse all workers →
        </button>
      </div>

      {catalog.loading && <p role="status">Loading services…</p>}
      {catalog.error && (
        <p role="alert">Could not load services. <button className="btn sm secondary" type="button" onClick={catalog.retry}>Retry</button></p>
      )}
      <div className="categories">
        {serviceCategories.map((service) => {
          const filter = serviceFilter(service.name, catalog.data ?? []);
          return <button
            className="cat-card"
            key={service.name}
            type="button"
            disabled={!filter}
            onClick={() => onService(filter)}
          >
            <span className="icon">{service.icon}</span>
            <strong>{service.name === 'Repair' ? 'General repair' : service.name}</strong>
            <small>{catalog.data && !filter ? 'Currently unavailable' : service.description} {filter && '→'}</small>
          </button>;
        })}
      </div>
    </div>
  );
}

function HowItWorks() {
  return (
    <div className="how-bg">
      <div className="container section">
        <div className="section-head">
          <div>
            <div className="eyebrow section-eyebrow">Made to be simple</div>
            <h2>From a problem to the right person.</h2>
          </div>
        </div>

        <div className="steps">
          {HIRING_STEPS.map((step) => (
            <div className="step-card" key={step.number}>
              <span className="step-number">{step.number}</span>
              <h3>{step.title}</h3>
              <p>{step.description}</p>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function WorkerCallToAction({ navigate }) {
  return (
    <div className="container section">
      <div className="cta-block">
        <div>
          <div className="eyebrow cta-eyebrow">For skilled local workers</div>
          <h2>Great at your work?<br />Let people find you.</h2>
          <p>Create a profile and list your skills in the worker directory.</p>
        </div>
        <button className="btn" type="button" onClick={() => navigate('worker')}>
          Explore Worker Dashboard →
        </button>
      </div>
    </div>
  );
}

/** Homepage: compose the independent sections in the order shown to visitors. */
export default function Home({ prompt, setPrompt, onFindMatch, navigate, onService, catalog, notify }) {
  return (
    <section className="view active">
      <HomeHero
        prompt={prompt}
        setPrompt={setPrompt}
        onFindMatch={onFindMatch}
        notify={notify}
      />
      <TrustStrip />
      <ServiceGrid onService={onService} navigate={navigate} catalog={catalog} />
      <HowItWorks />
      <WorkerCallToAction navigate={navigate} />
    </section>
  );
}
