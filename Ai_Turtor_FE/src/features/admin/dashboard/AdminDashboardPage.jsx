import { useNavigate } from 'react-router-dom';
import AdminDashboard from './AdminDashboard';
import TodayTasks from './TodayTasks';
import PasswordResetNotice from '../management/PasswordResetNotice';
import { useAdminDashboardController } from './useAdminDashboardController';
import PageHeader from '../../../components/common/PageHeader';
import { uiCopy } from '../../../constants/uiCopy';

export default function AdminDashboardPage({ triggerToast }) {
  const navigate = useNavigate();
  const dashboard = useAdminDashboardController({ triggerToast });
  return (
    <div className="portal-section admin-route-page">
      <PageHeader {...uiCopy.admin.dashboard} eyebrow="Quản trị hệ thống" />
      <PasswordResetNotice onNavigate={navigate} />
      <TodayTasks onNavigate={navigate} />
      <AdminDashboard
        adminStats={dashboard.adminStats}
        statsReady={dashboard.statsReady}
        onNavigate={navigate}
      />
    </div>
  );
}
