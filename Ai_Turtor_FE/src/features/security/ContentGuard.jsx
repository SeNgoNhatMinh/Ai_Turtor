import { useEffect, useLayoutEffect, useMemo, useState } from 'react';
import { createPortal } from 'react-dom';
import { RotateCw, ShieldAlert } from 'lucide-react';
import { isBlockedShortcut, watchDevtools } from './guardRules';
import { ContentGuardContext } from './contentGuardContext';
import './ContentGuard.css';

let consoleWarned = false;

function warnInConsole() {
  if (consoleWarned) return;
  consoleWarned = true;
  console.log('%cDừng lại!', 'color:#d92d20;font-size:30px;font-weight:800');
  console.log(
    '%cCông cụ này dành cho nhà phát triển. Trang học sẽ tạm khóa khi DevTools đang mở; '
      + 'kết quả bài làm của bạn được ghi nhận cho giảng viên.',
    'font-size:14px;line-height:1.5',
  );
}

function LockOverlay({ isDarkMode }) {
  return (
    <div
      className={`content-guard-overlay${isDarkMode ? ' content-guard-overlay--dark' : ''}`}
      role="alertdialog"
      aria-modal="true"
      aria-labelledby="content-guard-title"
      aria-describedby="content-guard-text"
    >
      <div className="content-guard-overlay__card">
        <span className="content-guard-overlay__icon" aria-hidden="true">
          <ShieldAlert size={28} />
        </span>
        <h2 id="content-guard-title">Trang học đang tạm khóa</h2>
        <p id="content-guard-text">
          Hệ thống thấy DevTools hoặc một bảng bên của trình duyệt (ví dụ Gemini) đang mở cạnh trang.
          Hãy đóng nó để học tiếp. Bài làm của bạn vẫn được giữ nguyên.
        </p>
        <ul className="content-guard-overlay__steps">
          <li>Đóng DevTools bằng nút X ở góc của nó.</li>
          <li>Đóng bảng Gemini, bảng bên hoặc chế độ chia đôi tab của trình duyệt.</li>
          <li>Tải lại trang không mở khóa khi các bảng này vẫn đang mở.</li>
        </ul>
        <button type="button" className="content-guard-overlay__reload" onClick={() => window.location.reload()}>
          <RotateCw size={15} aria-hidden="true" />
          Đã đóng nhưng vẫn khóa? Tải lại trang
        </button>
      </div>
    </div>
  );
}

/**
 * Mounted around the signed-in app. For a student account it swallows the DevTools
 * shortcuts and the context menu, hides the whole app while DevTools or a docked side
 * panel is open, and lets AssessmentShield hide quizzes while the page is unfocused.
 */
export default function ContentGuard({ active = false, isDarkMode = false, children }) {
  // null until the first check. A student page is not put in the DOM before DevTools and
  // docked panels are ruled out, so a reload with them open shows nothing to read.
  const [detected, setDetected] = useState(null);
  // Once shown, the page stays mounted while locked, so work in progress survives.
  const [revealed, setRevealed] = useState(false);
  if (active && detected === false && !revealed) setRevealed(true);
  const locked = active && detected === true;
  const showChildren = !active || revealed || detected === false;
  const value = useMemo(() => ({ active }), [active]);

  // A layout effect runs the first check before the browser paints anything.
  useLayoutEffect(() => {
    if (!active) return undefined;
    const onKeyDown = (event) => {
      if (!isBlockedShortcut(event)) return;
      event.preventDefault();
      event.stopPropagation();
    };
    const onContextMenu = (event) => event.preventDefault();
    window.addEventListener('keydown', onKeyDown, true);
    window.addEventListener('contextmenu', onContextMenu, true);
    const stop = watchDevtools(setDetected);
    warnInConsole();
    return () => {
      window.removeEventListener('keydown', onKeyDown, true);
      window.removeEventListener('contextmenu', onContextMenu, true);
      stop();
    };
  }, [active]);

  useEffect(() => {
    if (!locked) return undefined;
    document.body.classList.add('content-guard-locked');
    return () => document.body.classList.remove('content-guard-locked');
  }, [locked]);

  return (
    <ContentGuardContext.Provider value={value}>
      {showChildren && children}
      {locked && createPortal(<LockOverlay isDarkMode={isDarkMode} />, document.body)}
    </ContentGuardContext.Provider>
  );
}
