import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App'
import { animateClosingPopups } from './motion'
import './index.css'

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
)

animateClosingPopups()
