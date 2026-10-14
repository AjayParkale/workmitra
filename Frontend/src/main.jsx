import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.jsx';

// All styles are imported in the original cascade order.
import './styles/index.css';

createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
