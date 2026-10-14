import React from 'react';
function BookingCard({ booking }) {
  const statusStyle = booking.status === 'Confirmed' ? 'green' : 'orange';
  const progressStages = [1, 2, 3, 4];

  return (
    <article className="panel booking-card">
      <div className="booking-top">
        <small>REQUEST #{booking.id}</small>
        <span className={`pill ${statusStyle}`}>{booking.status}</span>
      </div>

      <h3>{booking.job}</h3>
      <p>👷 {booking.name}</p>
      <p>📅 {booking.date}</p>

      <div className="booking-progress">
        {progressStages.map((stage) => (
          <span key={stage} className={booking.progress >= stage ? 'done' : ''} />
        ))}
      </div>

      <div className="booking-bottom">
        <small>Request → Accepted → Completed → Reviewed</small>
        <span className="demo-label">Demo</span>
      </div>
    </article>
  );
}

export default function Bookings({ bookings }) {
  return (
    <section className="view active">
      <div className="container">
        <div className="page-head">
          <div className="eyebrow page-eyebrow">Customer dashboard</div>
          <h1>My work requests</h1>
          <p>
            View your bookings and track the progress of each job. All entries here
            are sample data.
          </p>
        </div>

        <div className="booking-list">
          {bookings.map((booking) => (
            <BookingCard booking={booking} key={booking.id} />
          ))}
        </div>
      </div>
    </section>
  );
}
