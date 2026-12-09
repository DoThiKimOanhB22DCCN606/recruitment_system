import { createTheme, alpha } from '@mui/material/styles';

// Design tokens taken from the reference design (red brand, Inter, light grey canvas,
// white rounded-xl surfaces, pill badges). Every page reads colours from here.
const brand = {
  main: '#DC2626',
  light: '#EF4444',
  dark: '#B91C1C',
  tint: '#FEE2E2',
  soft: '#FEF2F2',
  activeBg: 'rgba(254, 226, 226, 0.5)',
  activeText: '#AF1B1B',
  avatarGradient: 'linear-gradient(135deg, #3B82F6, #9333EA)',
  unreadBg: '#FEF2F2',
  surfaceBorder: '#F3F3F3',
};

const gray = {
  50: '#F9FAFB',
  100: '#F3F4F6',
  200: '#E5E7EB',
  300: '#D1D5DB',
  400: '#9CA3AF',
  500: '#6B7280',
  600: '#4B5563',
  700: '#374151',
  800: '#1F2937',
  900: '#111827',
};

// Soft badge colours: tinted background, dark text, light border (reference StatusBadge).
const soft = {
  default: { bg: gray[100], text: gray[800], border: gray[300] },
  primary: { bg: brand.tint, text: '#991B1B', border: '#FCA5A5' },
  secondary: { bg: '#E0E7FF', text: '#3730A3', border: '#A5B4FC' },
  error: { bg: '#FEE2E2', text: '#991B1B', border: '#FCA5A5' },
  warning: { bg: '#FEF3C7', text: '#92400E', border: '#FCD34D' },
  info: { bg: '#DBEAFE', text: '#1E40AF', border: '#93C5FD' },
  success: { bg: '#DCFCE7', text: '#166534', border: '#86EFAC' },
};

const shadow = {
  sm: '0 1px 2px 0 rgba(0, 0, 0, 0.05)',
  md: '0 4px 6px -1px rgba(0, 0, 0, 0.08), 0 2px 4px -2px rgba(0, 0, 0, 0.06)',
  lg: '0 10px 15px -3px rgba(0, 0, 0, 0.08), 0 4px 6px -4px rgba(0, 0, 0, 0.06)',
};

const chipColorOverrides = Object.entries(soft).map(([color, c]) => ({
  props: { color, variant: 'filled' },
  style: {
    backgroundColor: c.bg,
    color: c.text,
    border: `1px solid ${c.border}`,
    '& .MuiChip-icon, & .MuiChip-deleteIcon': { color: c.text },
  },
}));

const theme = createTheme({
  palette: {
    primary: { main: brand.main, light: brand.light, dark: brand.dark, contrastText: '#FFFFFF' },
    secondary: { main: gray[800], contrastText: '#FFFFFF' },
    success: { main: '#16A34A' },
    warning: { main: '#D97706' },
    info: { main: '#2563EB' },
    error: { main: '#DC2626' },
    background: { default: '#F3F3F3', paper: '#FFFFFF' },
    text: { primary: '#16151C', secondary: gray[600] },
    divider: gray[200],
    grey: gray,
    brand,
    soft,
  },
  typography: {
    fontFamily: "'Inter', system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif",
    h4: { fontWeight: 700, fontSize: '1.75rem', lineHeight: 1.2 },
    h5: { fontWeight: 700, fontSize: '1.375rem', lineHeight: 1.3 },
    h6: { fontWeight: 600, fontSize: '1.125rem' },
    subtitle1: { fontWeight: 600 },
    subtitle2: { fontWeight: 600 },
    button: { textTransform: 'none', fontWeight: 500 },
  },
  shape: { borderRadius: 6 },
  customShadows: shadow,
  components: {
    MuiCssBaseline: {
      styleOverrides: {
        body: {
          backgroundColor: '#F3F3F3',
          WebkitFontSmoothing: 'antialiased',
          MozOsxFontSmoothing: 'grayscale',
          textRendering: 'optimizeLegibility',
        },
      },
    },
    MuiButton: {
      defaultProps: { disableElevation: true },
      styleOverrides: {
        root: { borderRadius: 6, fontWeight: 500, transition: 'all 0.2s' },
        sizeMedium: { minHeight: 36 },
        contained: { boxShadow: shadow.sm, '&:hover': { boxShadow: shadow.sm } },
        outlined: { backgroundColor: '#FFFFFF' },
        outlinedPrimary: {
          borderColor: brand.main,
          '&:hover': { borderColor: brand.dark, backgroundColor: brand.soft },
        },
      },
    },
    MuiIconButton: {
      styleOverrides: { root: { borderRadius: 8 } },
    },
    MuiPaper: {
      styleOverrides: {
        rounded: { borderRadius: 12 },
        outlined: { borderColor: gray[200] },
        elevation1: { boxShadow: shadow.md, border: '1px solid #F3F3F3' },
        elevation2: { boxShadow: shadow.md, border: '1px solid #F3F3F3' },
        elevation3: { boxShadow: shadow.md, border: '1px solid #F3F3F3' },
        elevation8: { boxShadow: shadow.lg, border: `1px solid ${gray[200]}` },
      },
    },
    MuiCard: {
      styleOverrides: {
        root: { borderRadius: 12, boxShadow: shadow.md, border: '1px solid #F3F3F3' },
      },
    },
    MuiMenu: {
      styleOverrides: { paper: { borderRadius: 8, marginTop: 4 } },
    },
    MuiOutlinedInput: {
      styleOverrides: {
        root: {
          borderRadius: 6,
          backgroundColor: '#FFFFFF',
          '& .MuiOutlinedInput-notchedOutline': { borderColor: gray[300] },
          '&:hover:not(.Mui-disabled):not(.Mui-error) .MuiOutlinedInput-notchedOutline': { borderColor: gray[400] },
          '&.Mui-focused:not(.Mui-error) .MuiOutlinedInput-notchedOutline': { borderColor: brand.light, borderWidth: 1 },
          '&.Mui-focused:not(.Mui-error)': { boxShadow: `0 0 0 2px ${alpha(brand.light, 0.35)}` },
        },
      },
    },
    MuiInputLabel: {
      styleOverrides: {
        root: { color: gray[700], '&.Mui-focused:not(.Mui-error)': { color: brand.dark } },
      },
    },
    MuiTableContainer: {
      styleOverrides: { root: { borderRadius: 12 } },
    },
    MuiTableHead: {
      styleOverrides: { root: { backgroundColor: gray[50] } },
    },
    MuiTableCell: {
      styleOverrides: {
        root: { borderBottomColor: gray[200], fontSize: '0.875rem', padding: '14px 16px' },
        head: { fontWeight: 500, color: gray[600], whiteSpace: 'nowrap' },
        sizeSmall: { padding: '10px 16px' },
      },
    },
    MuiTableRow: {
      styleOverrides: {
        root: {
          '&.MuiTableRow-hover:hover': { backgroundColor: gray[50] },
          '&:last-child td': { borderBottom: 0 },
        },
      },
    },
    MuiChip: {
      styleOverrides: {
        root: { borderRadius: 9999, fontWeight: 500, fontSize: '0.75rem' },
        outlined: { backgroundColor: '#FFFFFF' },
      },
      variants: chipColorOverrides,
    },
    MuiDialog: {
      styleOverrides: { paper: { borderRadius: 12, boxShadow: shadow.lg } },
    },
    MuiDialogTitle: {
      styleOverrides: { root: { fontWeight: 700, fontSize: '1.125rem' } },
    },
    MuiBackdrop: {
      styleOverrides: {
        root: {
          '&:not(.MuiBackdrop-invisible)': {
            backgroundColor: 'rgba(0, 0, 0, 0.6)',
            backdropFilter: 'blur(4px)',
          },
        },
      },
    },
    MuiAlert: {
      styleOverrides: { root: { borderRadius: 8, alignItems: 'center' } },
    },
    MuiTabs: {
      styleOverrides: { indicator: { height: 3, borderRadius: 3 } },
    },
    MuiTab: {
      styleOverrides: { root: { textTransform: 'none', fontWeight: 500, minHeight: 44 } },
    },
    MuiLink: {
      defaultProps: { underline: 'hover' },
      styleOverrides: { root: { fontWeight: 500 } },
    },
    MuiTooltip: {
      styleOverrides: { tooltip: { borderRadius: 6, backgroundColor: gray[800], fontSize: '0.75rem' } },
    },
    MuiLinearProgress: {
      styleOverrides: { root: { borderRadius: 9999 } },
    },
  },
});

export default theme;
