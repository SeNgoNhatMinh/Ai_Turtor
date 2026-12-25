import { useCallback, useEffect, useMemo, useState } from 'react';
import Header from '../../components/Header';
import MobileNavigationDrawer from '../../components/MobileNavigationDrawer';
import Sidebar from '../../components/Sidebar';
import Toast from '../../components/Toast';
import { closeActiveConfirm } from '../../components/common/confirmDialog';
import AnnouncementBar from '../../features/announcements/AnnouncementBar';
import { findNavigationItem, getNavigationForRole } from '../../config/navigation';
import { ACCOUNT_ROLES, normalizeAccountRole } from '../../constants/roles';
import ContentGuard from '../../features/security/ContentGuard';
import { useStudentProfileDetails } from '../../features/student/profile/useStudentProfileDetails';
import { CONTENT_GUARD_ENABLED } from '../../features/security/guardRules';
import useResponsiveViewport from '../../hooks/useResponsiveViewport';
import './AuthedLayout.css';

const PROFILE_TABS = {
  student: 'student-profile',
  teacher: 'teacher-profile',
  senior: 'senior-profile',
  admin: 'admin-profile',
};

const GUIDE_COLLAPSED_KEY = 'ai-tutor.guide-collapsed';
// Below this width the guide starts as the mini guide, as YouTube's does.
const GUIDE_FULL_MIN_WIDTH = 1024;

function readGuideCollapsed() {
  try {
    return window.localStorage.getItem(GUIDE_COLLAPSED_KEY) === '1';
  } catch {
    return false;
  }
}

function storeGuideCollapsed(collapsed) {
  try {
    window.localStorage.setItem(GUIDE_COLLAPSED_KEY, collapsed ? '1' : '0');
  } catch {
    // Private browsing: the choice lasts for this page only.
  }
}

export default function AuthedLayout({
  activeRole,
  activeTab,
  switchTab,
  isDarkMode,
  setIsDarkMode,
  currentUser,
  courseId,
  classId,
  onLogout,
  toastMessage,
  onCloseToast,
  children,
}) {
  // The login response has no student code; the profile API does. Other roles do not call it.
  const { details: studentDetails } = useStudentProfileDetails(
    activeRole === 'student' ? currentUser?.id || currentUser?.userId : '',
  );
  const studentCode = studentDetails?.studentCode || '';
  const isFocusedStudentChat = activeRole === 'student' && activeTab === 'student-chat';
  const { isMobile, width: viewportWidth } = useResponsiveViewport();
  const [isMobileNavigationOpen, setIsMobileNavigationOpen] = useState(false);
  const narrowGuide = viewportWidth < GUIDE_FULL_MIN_WIDTH;
  const [guideCollapsed, setGuideCollapsed] = useState(() => narrowGuide || readGuideCollapsed());
  const [guideWasNarrow, setGuideWasNarrow] = useState(narrowGuide);
  if (guideWasNarrow !== narrowGuide) {
    // Narrowing the window folds the guide; widening it again restores the saved choice.
    setGuideWasNarrow(narrowGuide);
    setGuideCollapsed(narrowGuide || readGuideCollapsed());
  }
  const toggleGuide = useCallback(() => {
    const next = !guideCollapsed;
    setGuideCollapsed(next);
    storeGuideCollapsed(next);
  }, [guideCollapsed]);
  const navigationItems = useMemo(
    () => getNavigationForRole(currentUser?.originalRole || currentUser?.role || activeRole),
    [activeRole, currentUser?.originalRole, currentUser?.role],
  );
  const activePageLabel = findNavigationItem(navigationItems, activeTab)?.label || 'AI Tutor';
  // Only real student accounts are guarded; staff previewing the student view keep their tools.
  const guardStudent = CONTENT_GUARD_ENABLED && Boolean(currentUser)
    && normalizeAccountRole(currentUser.originalRole || currentUser.role) === ACCOUNT_ROLES.STUDENT;
  const openMobileNavigation = useCallback(() => setIsMobileNavigationOpen(true), []);
  const closeMobileNavigation = useCallback(() => setIsMobileNavigationOpen(false), []);
  const navigateHome = useCallback(() => {
    const firstNavigationKey = navigationItems[0]?.key;
    if (firstNavigationKey) switchTab?.(firstNavigationKey);
  }, [navigationItems, switchTab]);
  const profileTab = PROFILE_TABS[activeRole];
  const openProfilePage = useCallback(() => switchTab?.(profileTab), [profileTab, switchTab]);
  const openProfileFromNavigation = useCallback(() => {
    setIsMobileNavigationOpen(false);
    openProfilePage();
  }, [openProfilePage]);

  useEffect(() => {
    // A confirm portal must never survive a page/tab change and cover the app.
    closeActiveConfirm();
    return closeActiveConfirm;
  }, [activeTab]);

  useEffect(() => {
    const frame = window.requestAnimationFrame(() => setIsMobileNavigationOpen(false));
    return () => window.cancelAnimationFrame(frame);
  }, [activeTab, isMobile]);

  return (
    <ContentGuard active={guardStudent} isDarkMode={isDarkMode}>
      <div className={`app-container role-${activeRole} ${isDarkMode ? 'dark' : 'light'} ${isMobile ? 'app-container--mobile' : ''} ${isFocusedStudentChat ? 'app-container--focused-chat' : ''}`}>
        <Header
          activeRole={activeRole}
          activePageLabel={activePageLabel}
          isMobile={isMobile}
          onOpenNavigation={openMobileNavigation}
          navigationCollapsed={guideCollapsed}
          onToggleNavigation={toggleGuide}
          onNavigateHome={navigateHome}
          isDarkMode={isDarkMode}
          setIsDarkMode={setIsDarkMode}
          currentUser={currentUser}
          studentCode={studentCode}
          onLogout={onLogout}
          onOpenProfilePage={openProfilePage}
        />
        <div className="main-layout">
          {!isMobile && (
            <Sidebar
              accountRole={currentUser?.originalRole || currentUser?.role}
              activeRole={activeRole}
              activeTab={activeTab}
              switchTab={switchTab}
              courseId={courseId}
              classId={classId}
              collapsed={guideCollapsed}
              onToggle={toggleGuide}
            />
          )}
          <main id="main-content" className="content-wrapper" tabIndex="-1">
            {/* The focused student chat uses the whole screen, so notices stay on the other pages. */}
            {!isFocusedStudentChat && <AnnouncementBar userId={currentUser?.id || currentUser?.userId} />}
            {children}
          </main>
        </div>
        {isMobile && (
          <MobileNavigationDrawer
            open={isMobileNavigationOpen}
            onClose={closeMobileNavigation}
            accountRole={currentUser?.originalRole || currentUser?.role}
            activeRole={activeRole}
            activeTab={activeTab}
            switchTab={switchTab}
            currentUser={currentUser}
            studentCode={studentCode}
            courseId={courseId}
            classId={classId}
            onLogout={onLogout}
            onOpenProfile={openProfileFromNavigation}
          />
        )}
        {toastMessage && <Toast message={toastMessage} onClose={onCloseToast} />}
      </div>
    </ContentGuard>
  );
}
