import { createTheme } from '@mui/material/styles';
import type { ThemeMode } from '@/hooks/useThemeMode';

export function createAppTheme(mode: ThemeMode) {
  const dark = mode === 'dark';

  return createTheme({
    palette: {
      mode,
      primary: {
        main: dark ? '#e4b15a' : '#1f4a38',
        contrastText: dark ? '#1c140c' : '#f6efe4',
      },
      secondary: {
        main: dark ? '#f0a06a' : '#c4622d',
        contrastText: '#1c140c',
      },
      background: {
        default: dark ? '#110e14' : '#f3ecdf',
        paper: dark ? '#1b1722' : '#fffaf3',
      },
      text: {
        primary: dark ? '#f6efe4' : '#1c140c',
        secondary: dark ? '#b5a898' : '#6e6256',
      },
      success: { main: dark ? '#8fd0b0' : '#1f7a4d' },
      warning: { main: dark ? '#e4b15a' : '#a97820' },
      error: { main: dark ? '#ff8a80' : '#a33b32' },
      info: { main: dark ? '#9ecbff' : '#2458a6' },
    },
    typography: {
      fontFamily: '"Outfit", sans-serif',
      h1: { fontFamily: '"Fraunces", Georgia, serif', fontWeight: 560, letterSpacing: '-0.03em' },
      h2: { fontFamily: '"Fraunces", Georgia, serif', fontWeight: 560, letterSpacing: '-0.03em' },
      h3: { fontFamily: '"Fraunces", Georgia, serif', fontWeight: 560, letterSpacing: '-0.03em' },
      h4: { fontFamily: '"Fraunces", Georgia, serif', fontWeight: 560, letterSpacing: '-0.03em' },
      button: { fontWeight: 600 },
    },
    shape: { borderRadius: 16 },
    components: {
      MuiCssBaseline: {
        styleOverrides: {
          body: {
            backgroundColor: dark ? '#110e14' : '#f3ecdf',
            backgroundImage: dark
              ? 'radial-gradient(1000px 520px at 8% -10%, rgba(228, 177, 90, 0.22), transparent 55%), radial-gradient(800px 480px at 100% 0%, rgba(240, 160, 106, 0.16), transparent 46%)'
              : 'radial-gradient(1100px 560px at 8% -12%, #f8d7a4, transparent 55%), radial-gradient(820px 480px at 100% 0%, rgba(196, 98, 45, 0.18), transparent 48%)',
            backgroundAttachment: 'fixed',
          },
        },
      },
      MuiButton: {
        styleOverrides: {
          root: { textTransform: 'none', borderRadius: 999 },
        },
      },
      MuiPaper: {
        styleOverrides: {
          root: { backgroundImage: 'none' },
        },
      },
      MuiChip: {
        styleOverrides: {
          root: {
            fontWeight: 600,
            ...(dark
              ? {
                  '&.MuiChip-filled.MuiChip-colorWarning': {
                    backgroundColor: '#c46b2c',
                    color: '#fff6ea',
                  },
                }
              : {}),
          },
        },
      },
    },
  });
}
