import React, { useState } from 'react';
import Modal from '../ui/Modal.jsx';

/** Date text used by the browser's <input type="date" /> element. */
function tomorrowAsDateInput() {
  const date = new Date();
  date.setDate(date.getDate() + 1);

  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');

  return `${year}-${month}-${day}`;
}

export default function WorkRequestModal({ worker, initialText = '', onClose, onSubmit }) {
  const [description, setDescription] = useState(initialText);
  const [date, setDate] = useState(tomorrowAsDateInput);
  const [time, setTime] = useState('10:00');

  function handleSubmit(event) {
    event.preventDefault();

    // The backend will validate availability and booking conflicts later.
    if (date < tomorrowAsDateInput()) return;

    onSubmit({
      description: description.trim(),
      date,
      time,
    });
  }

  return (
    <Modal title="Request this worker" eyebrow="Demo work request" onClose={onClose}>
      <form className="form-stack" onSubmit={handleSubmit}>
        <p>No real worker will be contacted.</p>
        <p className="request-summary">
          To: {worker.name} · {worker.category} · Starting at ₹{worker.price}/{worker.rate}
        </p>

        <div>
          <label className="label" htmlFor="booking-desc">Describe the task *</label>
          <textarea
            className="textarea"
            id="booking-desc"
            required
            minLength={8}
            placeholder="Describe the job you need completed..."
            value={description}
            onChange={(event) => setDescription(event.target.value)}
          />
        </div>

        <div className="form-grid form-grid-no-margin">
          <div>
            <label className="label" htmlFor="booking-date">Preferred date *</label>
            <input
              className="input"
              id="booking-date"
              type="date"
              required
              min={tomorrowAsDateInput()}
              value={date}
              onChange={(event) => setDate(event.target.value)}
            />
          </div>
          <div>
            <label className="label" htmlFor="booking-time">Preferred time *</label>
            <input
              className="input"
              id="booking-time"
              type="time"
              required
              value={time}
              onChange={(event) => setTime(event.target.value)}
            />
          </div>
        </div>

        <div className="privacy-note">
          🔐 Your phone number stays private until the booking is accepted.
          Quotes must be approved before the job proceeds.
        </div>

        <button className="btn wide" type="submit">Create demo request →</button>
      </form>
    </Modal>
  );
}
