import React from 'react';
export default function KpiCard({ title, value, note }) {
  return (
    <div className="panel kpi">
      <small>{title}</small>
      <div className="value">{value}</div>
      <small>{note}</small>
    </div>
  );
}
