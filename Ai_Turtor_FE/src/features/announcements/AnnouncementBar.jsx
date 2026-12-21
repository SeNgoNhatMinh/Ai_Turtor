import { useState } from 'react';
import { Alert, Button } from 'antd';
import { X } from 'lucide-react';
import { AnnouncementsDrawer } from './AnnouncementsDrawer';
import { useMyAnnouncements } from './useMyAnnouncements';
import '../admin/management/AdminManagement.css';

const PREVIEW_LENGTH = 280;
const storageKey = (userId) => `ai-tutor:announcements:dismissed:${userId || 'guest'}`;

function readDismissed(userId) {
  try {
    const value = JSON.parse(window.localStorage.getItem(storageKey(userId)) || '[]');
    return Array.isArray(value) ? value : [];
  } catch {
    return [];
  }
}

/**
 * The newest announcement for the signed-in user, at the top of every page. Closing it hides
 * that one on this browser; "Xem tất cả" lists every current announcement again.
 */
export default function AnnouncementBar({ userId }) {
  const [dismissed, setDismissed] = useState(() => readDismissed(userId));
  const [open, setOpen] = useState(false);
  const query = useMyAnnouncements(userId);
  const all = query.data || [];
  const shown = all.find((item) => !dismissed.includes(item.id));
  if (!all.length) return null;

  const dismiss = (id) => {
    const next = [...new Set([...dismissed, id])].filter((item) => all.some((row) => row.id === item));
    setDismissed(next);
    try {
      window.localStorage.setItem(storageKey(userId), JSON.stringify(next));
    } catch {
      // Private mode: it comes back after a reload, which is acceptable.
    }
  };
  const content = shown && shown.content.length > PREVIEW_LENGTH
    ? `${shown.content.slice(0, PREVIEW_LENGTH)}...`
    : shown?.content;

  return (
    <>
      {shown && (
        <Alert
          className="announcement-bar"
          type="info"
          showIcon
          // antd shows the close button only when closeIcon is set in the object form.
          closable={{ closeIcon: <X size={14} aria-hidden="true" />, 'aria-label': 'Ẩn thông báo này' }}
          onClose={() => dismiss(shown.id)}
          title={shown.title}
          description={content}
          action={(
            <Button size="small" type="link" onClick={() => setOpen(true)}>
              {all.length > 1 ? `Xem tất cả (${all.length})` : 'Xem'}
            </Button>
          )}
        />
      )}
      {!shown && (
        <div className="announcement-bar" style={{ textAlign: 'right' }}>
          <Button size="small" type="link" onClick={() => setOpen(true)}>Thông báo ({all.length})</Button>
        </div>
      )}
      <AnnouncementsDrawer open={open} items={all} onClose={() => setOpen(false)} />
    </>
  );
}
