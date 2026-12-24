/**
 * Student content guard: keeps a quiz or a guided exercise from being read out by
 * browser tools while the student works on it.
 *
 * What a web page can do, and what it cannot:
 * - it can swallow the DevTools shortcuts and the context menu, notice DevTools or a
 *   browser side panel (Gemini in Chrome, reading list…) opening next to the page, and
 *   hide the assessment while the page is not focused, so an assistant reading or
 *   capturing the window sees a placeholder instead of the questions;
 * - it cannot stop DevTools opened from the browser menu with breakpoints disabled,
 *   an extension reading the DOM, a screenshot taken by the operating system, or a
 *   phone camera. Graded answers must therefore never depend on this guard alone.
 */

const TRUE_VALUES = new Set(['1', 'true', 'on', 'yes']);
const FALSE_VALUES = new Set(['0', 'false', 'off', 'no']);

/** VITE_CONTENT_GUARD=on|off; unset means on in production builds, off in dev and tests. */
export function resolveGuardFlag(value, fallback) {
  const text = String(value ?? '').trim().toLowerCase();
  if (TRUE_VALUES.has(text)) return true;
  if (FALSE_VALUES.has(text)) return false;
  return Boolean(fallback);
}

export const CONTENT_GUARD_ENABLED = resolveGuardFlag(
  import.meta.env?.VITE_CONTENT_GUARD,
  import.meta.env?.PROD,
);

/** Shortcuts that open DevTools, the page source or a saved copy of the page. */
export function isBlockedShortcut(event) {
  if (!event) return false;
  const key = String(event.key || '').toUpperCase();
  if (key === 'F12' || event.keyCode === 123) return true;
  const command = event.ctrlKey || event.metaKey;
  if (!command) return false;
  // macOS turns Option+letter into another character: read the physical key.
  const code = String(event.code || '');
  const letter = code.startsWith('Key') ? code.slice(3) : key;
  // Ctrl+Shift+I/J/C (Chrome, Edge), Ctrl+Shift+K/E/M (Firefox), Cmd+Shift+C (Safari).
  if (event.shiftKey && ['I', 'J', 'C', 'K', 'E', 'M'].includes(letter)) return true;
  // Cmd+Option+I/J/C/U on macOS.
  if (event.metaKey && event.altKey && ['I', 'J', 'C', 'U'].includes(letter)) return true;
  // Ctrl+U view source, Ctrl+S save page.
  return !event.shiftKey && !event.altKey && ['U', 'S'].includes(letter);
}

/** Whether a window is being used with a fine pointer (desktop): only there do docked panels exist. */
function hasFinePointer() {
  try {
    return window.matchMedia?.('(pointer: fine)')?.matches ?? true;
  } catch {
    return true;
  }
}

function sizeOf(view) {
  return {
    outerWidth: view.outerWidth,
    outerHeight: view.outerHeight,
    innerWidth: view.innerWidth,
    innerHeight: view.innerHeight,
    ratio: view.devicePixelRatio || 1,
  };
}

/** Space a docked panel takes before it counts: narrower than any DevTools or side panel. */
export const DOCKED_PANEL_MIN_PX = 150;

/** Browser bars above the page (tabs, toolbar, bookmarks, info bars) are never taller than this. */
const BROWSER_TOP_MAX_PX = 160;

/**
 * The least room a panel beside or below the page must take for the window to measure as
 * it does, at any page zoom. Zoom scales the page across and down alike, so the page keeps
 * its shape; a docked panel takes room in one direction only. This needs no earlier
 * measurement, so it also sees a panel that was open before the page loaded.
 *
 * @returns {{ side: number, bottom: number }}
 */
export function dockedPanelRoom(size) {
  const { outerWidth, outerHeight, innerWidth, innerHeight } = size;
  if (!(outerWidth > 0 && outerHeight > 0 && innerWidth > 0 && innerHeight > 0)) {
    return { side: 0, bottom: 0 };
  }
  return {
    // The largest zoom the height allows: nothing at all above or below the page.
    side: outerWidth - innerWidth * (outerHeight / innerHeight),
    // The largest zoom the width allows (nothing beside the page), under the tallest bars.
    bottom: outerHeight - BROWSER_TOP_MAX_PX - innerHeight * (outerWidth / innerWidth),
  };
}

/**
 * Whether a panel is docked beside or below the page, and the baseline for the next check.
 * The page's shape gives away a panel that is already open; comparing with the baseline
 * also catches a smaller one opening later, since a docked panel shrinks the page while
 * the window keeps its size. Resizing or zooming only sets a new baseline, so zoom never
 * looks like DevTools.
 *
 * @returns {{ baseline: object, docked: boolean }}
 */
export function dockedPanelState(baseline, current, { checkHeight = true } = {}) {
  const room = dockedPanelRoom(current);
  const misshapen = room.side >= DOCKED_PANEL_MIN_PX
    || (checkHeight && room.bottom >= DOCKED_PANEL_MIN_PX);
  const sameWindow = Math.abs(current.outerWidth - baseline.outerWidth) <= 8
    && Math.abs(current.outerHeight - baseline.outerHeight) <= 8
    && current.ratio === baseline.ratio;
  if (!sameWindow) return { baseline: current, docked: misshapen };
  const narrower = baseline.innerWidth - current.innerWidth >= DOCKED_PANEL_MIN_PX;
  const shorter = checkHeight && baseline.innerHeight - current.innerHeight >= DOCKED_PANEL_MIN_PX;
  return { baseline, docked: misshapen || narrower || shorter };
}

const TRAP_INTERVAL_MS = 1000;
const TRAP_PAUSE_MS = 150;
const CLEAN_CHECKS_TO_UNLOCK = 2;

/**
 * Watches for DevTools or a docked side panel. Calls onChange(open) at once with the first
 * verdict, before returning, then again on every change.
 *
 * - a debugger statement pauses only while DevTools is open, so a slow call means open;
 * - a docked panel leaves the page narrower or shorter than the window allows.
 *
 * @returns {() => void} stop
 */
export function watchDevtools(onChange, view = window) {
  // A string body keeps the statement out of reach of build-time debugger stripping.
  const trap = new Function('debugger');
  const checkHeight = hasFinePointer();
  let baseline = sizeOf(view);
  let trapOpen = false;
  let docked = false;
  let cleanChecks = 0;
  let reported = null;

  const report = () => {
    const open = trapOpen || docked;
    if (open === reported) return;
    reported = open;
    onChange(open);
  };

  const runTrap = () => {
    const started = performance.now();
    trap();
    if (performance.now() - started > TRAP_PAUSE_MS) {
      trapOpen = true;
      cleanChecks = 0;
    } else if (trapOpen && ++cleanChecks >= CLEAN_CHECKS_TO_UNLOCK) {
      trapOpen = false;
    }
  };

  const measure = () => {
    const next = dockedPanelState(baseline, sizeOf(view), { checkHeight });
    baseline = next.baseline;
    docked = next.docked;
  };

  const check = () => {
    runTrap();
    measure();
    report();
  };

  const checkSize = () => {
    measure();
    report();
  };

  // Check before the page is shown, not a second later: a reload with DevTools or a
  // panel already open must not show the page even for a moment.
  check();
  const timer = view.setInterval(check, TRAP_INTERVAL_MS);
  view.addEventListener('resize', checkSize);
  return () => {
    view.clearInterval(timer);
    view.removeEventListener('resize', checkSize);
  };
}

/** The page is "away" when hidden or not focused: DevTools, a side panel or another app has focus. */
export function isPageAway(doc = document) {
  if (!doc) return false;
  if (doc.visibilityState === 'hidden') return true;
  return typeof doc.hasFocus === 'function' ? !doc.hasFocus() : false;
}

export function subscribePageAway(callback, view = window, doc = document) {
  view.addEventListener('focus', callback);
  view.addEventListener('blur', callback);
  doc.addEventListener('visibilitychange', callback);
  return () => {
    view.removeEventListener('focus', callback);
    view.removeEventListener('blur', callback);
    doc.removeEventListener('visibilitychange', callback);
  };
}
