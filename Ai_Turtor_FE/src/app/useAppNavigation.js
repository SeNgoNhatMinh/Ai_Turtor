import { useEffect, useMemo, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { normalizeAppRole } from '../utils/formatters';
import {
  APP_UI_STATE_KEY,
  readJsonStorage,
  writeJsonStorage,
  writeLastPath,
} from '../utils/storage';
import { getHomeRouteForRole, getRouteForTab, getRouteState, isRestorablePath } from './routes';

export function useAppNavigation({ currentUser, currentUserRole }) {
  const location = useLocation();
  const navigate = useNavigate();
  const routeState = useMemo(() => getRouteState(location.pathname), [location.pathname]);
  const initialUiState = readJsonStorage(APP_UI_STATE_KEY, {});

  const [preferredRole, setPreferredRole] = useState(() => routeState?.role || initialUiState.activeRole || 'student');
  const [courseId, setCourseId] = useState(() => initialUiState.courseId || '');
  const [classId, setClassId] = useState(() => initialUiState.classId || '');
  const [isDarkMode, setIsDarkMode] = useState(() => Boolean(initialUiState.isDarkMode));
  const activeRole = routeState?.role || preferredRole;
  const activeTab = routeState?.tab || `${activeRole}-dashboard`;

  useEffect(() => {
    document.body.classList.toggle('theme-dark', isDarkMode);
    document.body.classList.toggle('theme-light', !isDarkMode);

    return () => {
      document.body.classList.remove('theme-dark', 'theme-light');
    };
  }, [isDarkMode]);

  useEffect(() => {
    writeJsonStorage(APP_UI_STATE_KEY, {
      activeRole,
      activeTab,
      courseId,
      classId,
      isDarkMode,
    });
  }, [activeRole, activeTab, courseId, classId, isDarkMode]);

  useEffect(() => {
    if (!currentUser) return;
    const nextPath = `${location.pathname}${location.search || ''}`;
    // Aliases, redirects and unknown URLs are never stored, so a reload cannot land
    // on an intermediate URL that sends the user somewhere else again.
    if (!isRestorablePath(location.pathname)) return;
    writeLastPath(nextPath);
  }, [currentUser, location.pathname, location.search]);

  // Redirects live in AppRouter alone: routeRedirects for aliases, WorkspaceRoute for a
  // page of another role, and the wildcard route for unknown URLs.

  const switchTab = (tab) => {
    const route = getRouteForTab(tab);
    if (route && route !== location.pathname) {
      navigate(route);
    }
  };

  const handleRoleChange = (role) => {
    const normalizedRole = normalizeAppRole(role);
    if (currentUser && currentUserRole !== 'admin' && normalizedRole !== currentUserRole) {
      navigate(getHomeRouteForRole(currentUserRole), { replace: true });
      return;
    }
    setPreferredRole(normalizedRole);
    navigate(getHomeRouteForRole(normalizedRole));
  };

  return {
    activeRole,
    activeTab,
    isDarkMode,
    setIsDarkMode,
    courseId,
    setCourseId,
    classId,
    setClassId,
    switchTab,
    handleRoleChange,
    navigate,
  };
}
