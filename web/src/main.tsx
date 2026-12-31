import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import { getSettings } from './state/settings'
import { applyLanguage } from './state/language'
import './styles.css'

// The language loads first, so the page never flashes in English.
void applyLanguage(getSettings().language).then(() => createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
))
