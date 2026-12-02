import { useEffect, useRef } from 'react';
import './AmbientLight.css';

const EASE = 0.14;      // share of the remaining distance covered per frame
const SETTLED = 0.5;    // px; the loop stops once the light is this close to the pointer

/**
 * Decorative light that drifts slowly and glides toward the pointer.
 *
 * - Pointer position goes straight to CSS variables in requestAnimationFrame,
 *   never through React state, so moving the mouse re-renders nothing.
 * - The frame loop stops as soon as the light reaches the pointer.
 * - Off on touch screens, small screens and with prefers-reduced-motion:
 *   the light then stays still (CSS handles the drift).
 *
 * Place it as the first child of a `position: relative` container; content
 * after it stacks above (see AmbientLight.css).
 */
export default function AmbientLight({ variant = 'page', fixed = false }) {
  const ref = useRef(null);

  useEffect(() => {
    const el = ref.current;
    if (!el || typeof window === 'undefined' || !window.matchMedia) return undefined;
    const canFollow = window.matchMedia('(hover: hover) and (pointer: fine) and (min-width: 768px)');
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
    if (!canFollow.matches || reduceMotion.matches) return undefined;

    let frame = 0;
    let pointerX = null;
    let pointerY = null;
    let x = null;
    let y = null;

    const tick = () => {
      frame = 0;
      const rect = el.getBoundingClientRect();
      if (!rect.width || pointerX === null) return;
      const targetX = pointerX - rect.left;
      const targetY = pointerY - rect.top;
      x = x === null ? targetX : x + (targetX - x) * EASE;
      y = y === null ? targetY : y + (targetY - y) * EASE;
      el.style.setProperty('--ambient-x', `${x.toFixed(1)}px`);
      el.style.setProperty('--ambient-y', `${y.toFixed(1)}px`);
      el.dataset.following = 'true';
      if (Math.abs(targetX - x) > SETTLED || Math.abs(targetY - y) > SETTLED) {
        frame = window.requestAnimationFrame(tick);
      }
    };

    const onPointerMove = (event) => {
      pointerX = event.clientX;
      pointerY = event.clientY;
      if (!frame) frame = window.requestAnimationFrame(tick);
    };

    window.addEventListener('pointermove', onPointerMove, { passive: true });
    return () => {
      window.removeEventListener('pointermove', onPointerMove);
      if (frame) window.cancelAnimationFrame(frame);
    };
  }, []);

  return (
    <div
      ref={ref}
      className={`ambient-light ambient-light--${variant}${fixed ? ' ambient-light--fixed' : ''}`}
      aria-hidden="true"
    >
      <span className="ambient-light__glow ambient-light__glow--a" />
      <span className="ambient-light__glow ambient-light__glow--b" />
      <span className="ambient-light__spot" />
    </div>
  );
}
