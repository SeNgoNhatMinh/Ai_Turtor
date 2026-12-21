import { Drawer } from 'antd';
import { formatDateTime } from '../admin/overview/courseFormat';
import { useMyAnnouncements } from './useMyAnnouncements';
import '../admin/management/AdminManagement.css';

/** Every current announcement, newest first. */
export function AnnouncementsDrawer({ open, items, onClose }) {
  return (
    <Drawer open={open} onClose={onClose} title="Thông báo" size={480}>
      {items.map((item) => (
        <article key={item.id} className="announcement-list__item">
          <strong>{item.title}</strong>
          <div className="admin-mgmt__muted">{formatDateTime(item.publishAt)}</div>
          <p className="admin-mgmt__content">{item.content}</p>
        </article>
      ))}
    </Drawer>
  );
}

/** The same list, loading the announcements itself (for places without the top bar's data). */
export function MyAnnouncementsDrawer({ userId, onClose }) {
  const items = useMyAnnouncements(userId).data || [];
  return <AnnouncementsDrawer open items={items} onClose={onClose} />;
}
