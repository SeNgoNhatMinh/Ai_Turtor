import { useEffect, useId, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import {
  ArrowRight,
  BadgeCheck,
  Bell,
  BellOff,
  BellRing,
  BookOpen,
  CheckCheck,
  Gauge,
  LifeBuoy,
  Mail,
  MessageSquareText,
  X,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { useNotifications } from './useNotifications';
import {
  formatRelativeTime,
  groupNotificationsByDay,
  notificationKind,
  resolveNotificationPath,
  supportLevelChange,
} from './notificationModel';
import BellAnnouncements from '../announcements/BellAnnouncements';
import { MyAnnouncementsDrawer } from '../announcements/AnnouncementsDrawer';
import './NotificationBell.css';

const KIND_ICONS = {
  'support-level': Gauge,
  'support-reply': MessageSquareText,
  'support-request': LifeBuoy,
  knowledge: BookOpen,
  'gold-qa': BadgeCheck,
  'admin-message': Mail,
  'reply-reminder': BellRing,
  general: Bell,
};
const TOAST_MS = 8000;

function placeNotificationLayer(anchor) {
  const rect = anchor?.getBoundingClientRect();
  if (!rect) return null;
  const width = Math.min(384, window.innerWidth - 16);
  let right = Math.max(8, window.innerWidth - rect.right);
  if (window.innerWidth - right - width < 8) {
    right = Math.max(8, window.innerWidth - width - 8);
  }
  return {
    top: rect.bottom + 8,
    right,
    width,
    maxHeight: Math.max(240, Math.min(560, window.innerHeight - rect.bottom - 16)),
  };
}

function KindIcon({ item }) {
  const kind = notificationKind(item);
  const Icon = KIND_ICONS[kind.key] || Bell;
  return (
    <span className={`notification-kind notification-kind--${kind.key}`} aria-hidden="true">
      <Icon size={16} strokeWidth={2.1} />
    </span>
  );
}

function LevelChange({ change }) {
  return (
    <span className="notification-level">
      <span className={`notification-level__pill is-${change.fromTone}`}>{change.from}</span>
      <ArrowRight size={12} aria-label="sang" />
      <span className={`notification-level__pill is-${change.toTone}`}>{change.to}</span>
      <span className={`notification-level__state${change.applied ? ' is-applied' : ''}`}>
        {change.applied ? 'Đã áp dụng' : 'Chờ duyệt'}
      </span>
    </span>
  );
}

function NotificationText({ item, now, showMeta = true }) {
  const kind = notificationKind(item);
  const change = supportLevelChange(item);
  const detail = change ? change.detail : item.body;
  const scope = [item.courseId, item.classId].filter(Boolean);
  const time = formatRelativeTime(item.createdAt, now);
  return (
    <span className="notification-item__text">
      <strong className="notification-item__title">{item.title}</strong>
      {change && <LevelChange change={change} />}
      {detail && <span className={`notification-item__body${kind.key === 'admin-message' ? ' is-full' : ''}`}>{detail}</span>}
      {showMeta && (
        <span className="notification-item__meta">
          <span className="notification-item__kind">{kind.label}</span>
          {scope.map((value) => <span key={value} className="notification-item__chip">{value}</span>)}
          {time && <time dateTime={item.createdAt}>{time}</time>}
        </span>
      )}
    </span>
  );
}

function PanelSkeleton() {
  return (
    <div className="notification-panel__skeleton" aria-hidden="true">
      {[0, 1, 2].map((row) => (
        <span key={row} className="notification-panel__skeleton-row">
          <span className="notification-panel__skeleton-icon" />
          <span className="notification-panel__skeleton-lines"><span /><span /></span>
        </span>
      ))}
    </div>
  );
}

export default function NotificationBell({ userId, accountRole = '', isDarkMode = false }) {
  const navigate = useNavigate();
  const panelId = useId();
  const rootRef = useRef(null);
  const layerRef = useRef(null);
  const toastClock = useRef({ id: '', remaining: TOAST_MS });
  const [open, setOpen] = useState(false);
  const [filter, setFilter] = useState('all');
  const [now, setNow] = useState(() => Date.now());
  const [arrival, setArrival] = useState(null);
  const [toastPaused, setToastPaused] = useState(false);
  const [layerStyle, setLayerStyle] = useState(null);
  const [showAnnouncements, setShowAnnouncements] = useState(false);
  const { notifications, unreadCount, isLoading, markRead, markAllRead } = useNotifications(userId, {
    onArrived: (item) => {
      setToastPaused(false);
      setNow(Date.now());
      setArrival(item);
    },
  });

  // The toast leaves after 8 s of being on screen; hovering or focusing it pauses the countdown.
  useEffect(() => {
    if (!arrival || toastPaused) return undefined;
    if (toastClock.current.id !== arrival.id) toastClock.current = { id: arrival.id, remaining: TOAST_MS };
    const clock = toastClock.current;
    const started = Date.now();
    const timer = window.setTimeout(() => setArrival(null), clock.remaining);
    return () => {
      window.clearTimeout(timer);
      clock.remaining = Math.max(0, clock.remaining - (Date.now() - started));
    };
  }, [arrival, toastPaused]);

  // Relative times ("5 phút trước") stay current while the panel is open.
  useEffect(() => {
    if (!open) return undefined;
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, [open]);

  const layerOpen = open || Boolean(arrival);
  useEffect(() => {
    if (!layerOpen) return undefined;
    const update = () => setLayerStyle(placeNotificationLayer(rootRef.current));
    update();
    window.addEventListener('resize', update);
    window.addEventListener('scroll', update, true);
    return () => {
      window.removeEventListener('resize', update);
      window.removeEventListener('scroll', update, true);
    };
  }, [layerOpen]);

  useEffect(() => {
    if (!layerOpen) return undefined;
    const onPointerDown = (event) => {
      const target = event.target;
      if (rootRef.current?.contains(target) || layerRef.current?.contains(target)) return;
      setOpen(false);
    };
    const onKeyDown = (event) => {
      if (event.key !== 'Escape') return;
      setOpen(false);
      setArrival(null);
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [layerOpen]);

  const togglePanel = () => {
    setNow(Date.now());
    setOpen((current) => !current);
  };

  const openNotification = async (item) => {
    setOpen(false);
    setArrival(null);
    if (item?.unread) {
      try {
        await markRead(item.id);
      } catch {
        // The ticket still opens if marking read fails; the badge refreshes on the next load.
      }
    }
    const path = resolveNotificationPath(item, accountRole);
    if (path) navigate(path);
  };

  const visible = filter === 'unread' ? notifications.filter((item) => item.unread) : notifications;
  const groups = groupNotificationsByDay(visible, now);
  const badge = unreadCount > 99 ? '99+' : String(unreadCount);
  const label = unreadCount
    ? `Thông báo, ${unreadCount} chưa đọc`
    : 'Thông báo';

  // announcementCount: admin announcements shown above, so an empty list means no personal ones.
  const renderList = (announcementCount = 0) => {
    if (isLoading && notifications.length === 0) return <PanelSkeleton />;
    if (visible.length === 0) {
      const allRead = notifications.length > 0;
      return (
        <div className="notification-panel__empty">
          <span className="notification-panel__empty-icon" aria-hidden="true">
            {allRead ? <CheckCheck size={20} /> : <BellOff size={20} />}
          </span>
          <strong>
            {allRead
              ? 'Bạn đã đọc hết thông báo'
              : announcementCount ? 'Chưa có thông báo riêng' : 'Chưa có thông báo'}
          </strong>
          <span>
            {allRead
              ? 'Thông báo mới sẽ hiện ở đây ngay khi có.'
              : 'Phản hồi hỗ trợ, đề xuất của AI và việc cần duyệt sẽ hiện ở đây.'}
          </span>
        </div>
      );
    }
    return groups.map((group) => (
      <section key={group.key} className="notification-group" aria-label={group.label}>
        <h3 className="notification-group__label">{group.label}</h3>
        <ul>
          {group.items.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                className={`notification-item${item.unread ? ' is-unread' : ''}`}
                onClick={() => openNotification(item)}
              >
                <KindIcon item={item} />
                {item.unread && <span className="notification-sr">Chưa đọc: </span>}
                <NotificationText item={item} now={now} />
                {item.unread && <span className="notification-item__dot" aria-hidden="true" />}
              </button>
            </li>
          ))}
        </ul>
      </section>
    ));
  };

  return (
    <div className="notification-bell" ref={rootRef}>
      <button
        type="button"
        className="notification-bell__trigger"
        aria-label={label}
        aria-haspopup="dialog"
        aria-expanded={open}
        aria-controls={panelId}
        onClick={togglePanel}
      >
        <Bell size={18} aria-hidden="true" />
        {unreadCount > 0 && <span className="notification-bell__badge">{badge}</span>}
      </button>
      <span className="notification-sr" aria-live="polite">
        {arrival ? `${arrival.title}. ${arrival.body}` : ''}
      </span>
      {layerOpen && layerStyle && createPortal(
        <div
          ref={layerRef}
          className={`notification-layer${isDarkMode ? ' notification-layer--dark' : ''}`}
          style={{ top: layerStyle.top, right: layerStyle.right, width: layerStyle.width }}
        >
          {arrival && !open && (
            <div
              className={`notification-toast notification-toast--${notificationKind(arrival).key}`}
              onMouseEnter={() => setToastPaused(true)}
              onMouseLeave={() => setToastPaused(false)}
              onFocus={() => setToastPaused(true)}
              onBlur={() => setToastPaused(false)}
            >
              <button
                type="button"
                className="notification-toast__open"
                onClick={() => openNotification(arrival)}
              >
                <KindIcon item={arrival} />
                <NotificationText item={arrival} now={now} showMeta={false} />
              </button>
              <button
                type="button"
                className="notification-toast__close"
                aria-label="Đóng thông báo"
                onClick={() => setArrival(null)}
              >
                <X size={14} aria-hidden="true" />
              </button>
              <span
                key={arrival.id}
                className="notification-toast__progress"
                style={{ animationDuration: `${TOAST_MS}ms`, animationPlayState: toastPaused ? 'paused' : 'running' }}
                aria-hidden="true"
              />
            </div>
          )}
          {open && (
            <div
              className="notification-panel"
              id={panelId}
              role="dialog"
              aria-label="Thông báo"
              style={{ maxHeight: layerStyle.maxHeight }}
            >
              <header className="notification-panel__header">
                <div className="notification-panel__heading">
                  <strong>Thông báo</strong>
                  {unreadCount > 0 && <span className="notification-panel__count">{badge} mới</span>}
                </div>
                {unreadCount > 0 && (
                  <button type="button" className="notification-panel__read-all" onClick={markAllRead}>
                    <CheckCheck size={14} aria-hidden="true" />
                    Đánh dấu đã đọc
                  </button>
                )}
              </header>
              <div className="notification-panel__filters" role="group" aria-label="Lọc thông báo">
                <button
                  type="button"
                  aria-pressed={filter === 'all'}
                  onClick={() => setFilter('all')}
                >
                  Tất cả
                </button>
                <button
                  type="button"
                  aria-pressed={filter === 'unread'}
                  onClick={() => setFilter('unread')}
                >
                  Chưa đọc{unreadCount > 0 ? ` (${badge})` : ''}
                </button>
              </div>
              <div className="notification-panel__list">
                {/* Announcements from the admin come first; the personal notifications follow. */}
                <BellAnnouncements
                  userId={userId}
                  formatTime={(value) => formatRelativeTime(value, now)}
                  onOpen={() => { setOpen(false); setShowAnnouncements(true); }}
                >
                  {(announcementCount) => renderList(announcementCount)}
                </BellAnnouncements>
              </div>
            </div>
          )}
        </div>,
        document.body,
      )}
      {showAnnouncements && (
        <MyAnnouncementsDrawer userId={userId} onClose={() => setShowAnnouncements(false)} />
      )}
    </div>
  );
}
