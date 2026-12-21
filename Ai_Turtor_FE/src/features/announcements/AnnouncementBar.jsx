import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Alert, Button, Drawer } from 'antd';
import { X } from 'lucide-react';
import { announcementsApi } from '../../services/adminManagementApi';
import { formatDateTime } from '../admin/overview/courseFormat';
import { MY_ANNOUNCEMENTS_KEY } from '../admin/management/managementQueries';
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
  const query = useQuery({
    queryKey: [...MY_ANNOUNCEMENTS_KEY, userId || ''],
    queryFn: ({ signal }) => announcementsApi.mine({ signal }),
    enabled: Boolean(userId),
    staleTime: 60_000,
    refetchInterval: 5 * 60_000,
    retry: false,
  });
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
      <Drawer open={open} onClose={() => setOpen(false)} title="Thông báo" size={480}>
        {all.map((item) => (
          <article key={item.id} className="announcement-list__item">
            <strong>{item.title}</strong>
            <div className="admin-mgmt__muted">{formatDateTime(item.publishAt)}</div>
            <p className="admin-mgmt__content">{item.content}</p>
          </article>
        ))}
      </Drawer>
    </>
  );
}
