import { useEffect, useMemo, type ReactNode } from 'react';
import { CssBaseline, ThemeProvider } from '@mui/material';
import { useThemeMode } from '@/hooks/useThemeMode';
import { createAppTheme } from '@/theme/theme';

/**
 * Applies the current light or dark theme to everything inside it.
 *
 * The shop is styled in two ways, and both must switch together: MUI components
 * read the theme from ThemeProvider, while the CSS modules read the variables in
 * global.css.
 */
export default function AppTheme({ children }: { children: ReactNode }) {
  const { mode } = useThemeMode();
  // Rebuild the MUI theme only when the mode changes, not on every render.
  const theme = useMemo(() => createAppTheme(mode), [mode]);

  // Set data-theme on <html>, which selects the matching variables in global.css.
  useEffect(() => {
    document.documentElement.dataset.theme = mode;
  }, [mode]);

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      {children}
    </ThemeProvider>
  );
}
