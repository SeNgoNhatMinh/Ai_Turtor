import { theme } from 'antd';

/**
 * Chart colours. Light and dark steps were checked with the data-viz palette validator:
 * one series = blue; ordered support levels = a single-hue blue ramp; status colours are
 * reserved for outcomes and always shown with a text label.
 */
const PALETTE = {
  light: { series: '#257de0', ramp: ['#84b9f3', '#257de0', '#0f4a96'], unknown: '#c2c2c2' },
  dark: { series: '#338ced', ramp: ['#9dc8f7', '#338ced', '#1757ac'], unknown: '#5c5c5c' },
};
export const STATUS_COLORS = {
  good: '#0aac23', warning: '#fbb315', serious: '#f18a59', critical: '#dc3c3d', neutral: '#9c9c9c',
};

function isDarkColor(color) {
  const hex = String(color || '').replace('#', '');
  if (hex.length < 6) return false;
  const [r, g, b] = [0, 2, 4].map((index) => parseInt(hex.slice(index, index + 2), 16));
  return (0.2126 * r + 0.7152 * g + 0.0722 * b) < 110;
}

/** Ink, grid and series colours that follow the app's light or dark theme. */
export function useChartColors() {
  const { token } = theme.useToken();
  const dark = isDarkColor(token.colorBgContainer);
  const palette = dark ? PALETTE.dark : PALETTE.light;
  return {
    ...palette,
    dark,
    text: token.colorText,
    muted: token.colorTextSecondary,
    grid: dark ? '#303030' : '#e7e7e7',
    axis: dark ? '#474747' : '#c2c2c2',
    surface: token.colorBgContainer,
  };
}
