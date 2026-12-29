import React from 'react';
/** A shared dialog wrapper used by profiles, bookings and authentication. */
export default function Modal({ title, eyebrow, children, onClose, large = false }) {
  function closeWhenClickingBackdrop(event) {
    if (event.target === event.currentTarget) {
      onClose?.();
    }
  }

  return (
    <div className="overlay open" role="presentation" onMouseDown={closeWhenClickingBackdrop}>
      <div
        className={`modal ${large ? 'large' : ''}`}
        role="dialog"
        aria-modal="true"
        aria-label={title}
      >
        <div className="modal-head">
          <div>
            <span className="eyebrow">{eyebrow}</span>
            <h2 className="modal-title">{title}</h2>
          </div>
          <button
            className="icon-btn"
            type="button"
            disabled={!onClose}
            onClick={onClose}
            aria-label={`Close ${title}`}
          >
            ✕
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}
