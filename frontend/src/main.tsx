import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from '@/App';
import { ThemeModeProvider } from '@/hooks/useThemeMode';
import '@/styles/global.css';

/**
 * Browser entry point for the shop.
 *
 * Mounts React on the #root element from index.html. ThemeModeProvider sits
 * outside App so light and dark mode are available before any page renders.
 * global.css loads the shared colours, type, and form styles.
 */
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ThemeModeProvider>
      <App />
    </ThemeModeProvider>
  </StrictMode>,
);
