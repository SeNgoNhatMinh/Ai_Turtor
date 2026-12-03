import { useCallback, useEffect, useState } from 'react';
import {
  revealDurationMs,
  revealIndexAt,
  revealSourceMarkdown,
  safeRevealMarkdown,
  shouldRevealAnswer,
} from './markdownReveal';

// Re-rendering the markdown every frame is wasted work: text that grows 25 times
// a second already reads as continuous, at less than half the parsing cost.
const COMMIT_INTERVAL_MS = 40;

function usePrefersReducedMotion() {
  const [reduced, setReduced] = useState(() => (
    typeof window !== 'undefined'
    && typeof window.matchMedia === 'function'
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches
  ));

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return undefined;
    const media = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onChange = () => setReduced(media.matches);
    media.addEventListener('change', onChange);
    return () => media.removeEventListener('change', onChange);
  }, []);

  return reduced;
}

/**
 * Reveals a fresh answer at reading pace. Time-based, so it keeps pace on any
 * refresh rate and catches up at once when the tab was in the background.
 * `finish()` shows everything immediately.
 */
export function useMarkdownReveal(markdown, enabled = false) {
  const full = String(markdown || '');
  const source = revealSourceMarkdown(full);
  const reducedMotion = usePrefersReducedMotion();
  const animate = shouldRevealAnswer({ enabled, markdown: full, reducedMotion });
  const [revealState, setRevealState] = useState(() => ({ source, index: 0 }));
  const index = revealState.source === source ? revealState.index : 0;

  useEffect(() => {
    if (!animate) return undefined;

    const duration = revealDurationMs(source.length);
    let frame = 0;
    let start = 0;
    let lastCommit = -Infinity;
    let committed = -1;
    const tick = (now) => {
      if (!start) start = now;
      const next = revealIndexAt(source, now - start, duration);
      const finished = next >= source.length;
      if (next !== committed && (finished || now - lastCommit >= COMMIT_INTERVAL_MS)) {
        committed = next;
        lastCommit = now;
        setRevealState((state) => (
          state.source === source && state.index >= next ? state : { source, index: next }
        ));
      }
      if (!finished) frame = window.requestAnimationFrame(tick);
    };
    frame = window.requestAnimationFrame(tick);
    return () => window.cancelAnimationFrame(frame);
  }, [animate, source]);

  const finish = useCallback(() => {
    setRevealState({ source, index: source.length });
  }, [source]);

  const done = !animate || index >= source.length;
  return {
    text: done ? full : safeRevealMarkdown(source, index),
    done,
    finish,
  };
}
