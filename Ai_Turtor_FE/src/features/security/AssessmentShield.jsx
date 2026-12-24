import { EyeOff } from 'lucide-react';
import { useContentGuardActive, usePageAway } from './contentGuardContext';
import './ContentGuard.css';

const block = (event) => event.preventDefault();

/**
 * Wraps a quiz or an exercise. For a guarded student it cannot be copied, dragged or
 * printed, and it is hidden (not unmounted, so typed answers stay) while the page is
 * unfocused: DevTools, Gemini or another window then only sees the placeholder.
 */
export default function AssessmentShield({ children, disabled = false, label = 'bài kiểm tra' }) {
  const guarded = useContentGuardActive() && !disabled;
  const away = usePageAway(guarded);
  if (!guarded) return children;
  return (
    <div
      className={`assessment-shield${away ? ' is-away' : ''}`}
      onCopy={block}
      onCut={block}
      onDragStart={block}
      onContextMenu={block}
    >
      <div className="assessment-shield__content" aria-hidden={away || undefined} inert={away}>
        {children}
      </div>
      {away && (
        <div className="assessment-shield__cover" role="status">
          <EyeOff size={18} aria-hidden="true" />
          <strong>{`Đã tạm ẩn ${label}`}</strong>
          <span>
            Nội dung được ẩn khi trang học không được chọn (DevTools, Gemini hoặc cửa sổ khác).
            Nhấp vào trang để làm bài tiếp.
          </span>
        </div>
      )}
    </div>
  );
}
