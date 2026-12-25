import { useMyAnnouncements } from './useMyAnnouncements';

const preview = (text) => (text && text.length > 120 ? `${text.slice(0, 120)}...` : text);

/**
 * The announcements part of the notification panel: rendered only while the panel is open.
 * `children(count)` renders the personal notifications under it, knowing whether announcements exist.
 */
export default function BellAnnouncements({
  userId, formatTime, onOpen, children,
}) {
  const announcements = useMyAnnouncements(userId).data || [];
  if (!announcements.length) return children(0);
  return (
    <>
      <p className="notification-panel__section">Thông báo chung</p>
      <ul className="notification-announcements" aria-label="Thông báo chung">
        {announcements.map((item) => (
          <li key={item.id}>
            <button type="button" onClick={onOpen}>
              <strong>{item.title}</strong>
              {item.content && <span>{preview(item.content)}</span>}
              {item.publishAt && <small>{formatTime(item.publishAt)}</small>}
            </button>
          </li>
        ))}
      </ul>
      <p className="notification-panel__section">Thông báo của bạn</p>
      {children(announcements.length)}
    </>
  );
}
