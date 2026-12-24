import { memo, useMemo } from 'react';
import {
  ArrowRight,
  BookOpen,
  ChevronsLeft,
  ChevronsRight,
  GraduationCap,
  MessageSquareText,
  ShieldCheck,
} from 'lucide-react';
import { getNavigationForRole, resolveNavigationSelection } from '../config/navigation';
import GuideNav from './navigation/GuideNav';
import './Sidebar.css';

const WORKSPACE_CARDS = {
  teacher: {
    eyebrow: 'Không gian giảng dạy',
    title: 'Quản lý lớp học',
    detail: 'Theo dõi lớp và tiến độ sinh viên',
    button: 'Xem lớp học',
    tab: 'teacher-classes',
    icon: GraduationCap,
  },
  senior: {
    eyebrow: 'Kiểm duyệt chuyên môn',
    title: 'Senior Mentor',
    detail: 'Rà soát phản hồi và tri thức AI',
    button: 'Mở hàng đợi',
    tab: 'senior-review',
    icon: ShieldCheck,
  },
};

/**
 * Desktop side guide. The header's menu button folds it between the full guide and the
 * 72 px mini guide; phones use MobileNavigationDrawer instead.
 */
function Sidebar({
  accountRole, activeRole, activeTab, switchTab, courseId, classId, collapsed = false, onToggle,
}) {
  const navigation = useMemo(
    () => getNavigationForRole(accountRole || activeRole),
    [accountRole, activeRole],
  );
  const selectedKey = resolveNavigationSelection(activeTab);
  const workspaceCard = WORKSPACE_CARDS[activeRole];
  const WorkspaceIcon = workspaceCard?.icon;

  return (
    <aside
      id="desktop-primary-navigation"
      className={`app-guide ${collapsed ? 'app-guide--mini' : 'app-guide--full'}`}
      aria-label="Thanh điều hướng chính"
      data-collapsed={collapsed ? 'true' : 'false'}
    >
      <div className="app-guide__scroll">
        <GuideNav
          navigation={navigation}
          selectedKey={selectedKey}
          onNavigate={switchTab}
          mini={collapsed}
          idPrefix="guide"
          label="Menu chính"
        />

        {!collapsed && activeRole === 'student' && (
          <section className="app-guide__card" aria-label="Môn học hiện tại">
            <span className="app-guide__card-eyebrow">
              <BookOpen size={16} aria-hidden="true" />
              Môn học hiện tại
            </span>
            <strong>{courseId || 'Chưa chọn môn'}</strong>
            <span className="app-guide__card-detail">
              {classId ? `Lớp ${classId}` : 'Chọn môn để bắt đầu học'}
            </span>
            <button type="button" onClick={() => switchTab('student-chat')} aria-label="Mở trò chuyện AI Tutor">
              <MessageSquareText size={16} aria-hidden="true" />
              <span>Hỏi AI Tutor</span>
              <ArrowRight size={15} aria-hidden="true" />
            </button>
          </section>
        )}

        {!collapsed && workspaceCard && (
          <section className="app-guide__card" aria-label={workspaceCard.eyebrow}>
            <span className="app-guide__card-eyebrow">
              <WorkspaceIcon size={16} aria-hidden="true" />
              {workspaceCard.eyebrow}
            </span>
            <strong>{workspaceCard.title}</strong>
            <span className="app-guide__card-detail">{workspaceCard.detail}</span>
            <button type="button" onClick={() => switchTab(workspaceCard.tab)}>
              <span>{workspaceCard.button}</span>
              <ArrowRight size={15} aria-hidden="true" />
            </button>
          </section>
        )}
      </div>

      {onToggle && (
        <div className="app-guide__footer">
          <button
            type="button"
            className="app-guide__toggle"
            onClick={onToggle}
            aria-expanded={!collapsed}
            aria-controls="desktop-primary-navigation"
            aria-label={collapsed ? 'Mở rộng thanh điều hướng' : 'Thu gọn thanh điều hướng'}
            title={collapsed ? 'Mở rộng' : 'Thu gọn'}
          >
            {collapsed
              ? <ChevronsRight size={20} aria-hidden="true" />
              : <ChevronsLeft size={20} aria-hidden="true" />}
            {!collapsed && <span>Thu gọn</span>}
          </button>
        </div>
      )}
    </aside>
  );
}

export default memo(Sidebar);
