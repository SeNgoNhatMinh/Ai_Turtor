import { lazy, Suspense, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  CalendarDays, House, KeyRound, LogIn, Mail, Pencil, ShieldCheck, Smartphone, UserRound,
} from 'lucide-react';
import { getAccountRoleLabel } from '../../../constants/roles';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import { InfoTile, ProfileSection } from '../../profile/ProfileTiles';
import { formatDate, getInitials } from '../../student/profile/studentProfileFormat';
import AdminKpiList from '../dashboard/AdminKpiList';
import { useAdminDashboardController } from '../dashboard/useAdminDashboardController';

const ChangePasswordModal = lazy(() => import('../../../components/common/ChangePasswordModal'));
const AdminAccountEditModal = lazy(() => import('./AdminAccountEditModal'));

const MISSING = '-';

/** The admin's own account: who is signed in, how to protect the account, and what it manages. */
export default function AdminAccountPage({ currentUser, updateCurrentUser, switchTab }) {
  const navigate = useNavigate();
  const userId = currentUser?.id || currentUser?.userId;
  const { profile, isLoading, error, updateProfile } = useProfile(userId);
  // No toast: the failure is shown inside the section.
  const { adminStats, statsReady, statsError } = useAdminDashboardController({});
  const [openModal, setOpenModal] = useState('');

  const info = { ...currentUser, ...profile };
  const isActive = info.isActive !== false;
  const roleLabel = getAccountRoleLabel(profile?.role || currentUser?.originalRole || currentUser?.role);
  const closeModal = () => setOpenModal('');

  return (
    <main className="student-profile">
      <div className="student-profile-topbar">
        <nav className="student-profile-breadcrumb" aria-label="Đường dẫn">
          <button type="button" onClick={() => switchTab?.('admin-dashboard')}>
            <House size={15} aria-hidden="true" /> Trang chủ
          </button>
          <span aria-hidden="true">/</span>
          <strong>Tài khoản của tôi</strong>
        </nav>
        <div className="student-profile-actions">
          <button type="button" className="student-profile-secondary" onClick={() => setOpenModal('security')}>
            <KeyRound size={16} aria-hidden="true" /> Đổi mật khẩu
          </button>
          <button
            type="button"
            className="student-profile-edit"
            onClick={() => setOpenModal('edit')}
            disabled={!profile}
          >
            <Pencil size={16} aria-hidden="true" /> Cập nhật tài khoản
          </button>
        </div>
      </div>

      {error && (
        <p className="student-profile-error" role="alert">
          {getUserFacingError(error, 'Không tải được tài khoản.')} Các ô trống bên dưới có thể chưa đúng, hãy tải lại trang.
        </p>
      )}

      <div className="student-profile-grid">
        <section className="student-profile-hero student-profile-section--full" aria-label="Tài khoản quản trị">
          <div className="student-profile-identity">
            <div className="student-profile-avatar" aria-hidden="true">
              {info.avatarUrl ? <img src={info.avatarUrl} alt="" /> : getInitials(info.fullName)}
            </div>
            <div>
              <span className="student-profile-eyebrow">Tài khoản quản trị</span>
              <h1>{info.fullName || (isLoading ? 'Đang tải...' : MISSING)}</h1>
              <div className="student-profile-chips">
                <span className="student-profile-chip is-info">
                  <ShieldCheck size={13} aria-hidden="true" />{roleLabel}
                </span>
                <span className={`student-profile-chip ${isActive ? 'is-success' : 'is-danger'}`}>
                  {isActive ? 'Đang hoạt động' : 'Đã khóa'}
                </span>
              </div>
            </div>
          </div>
          <div className="student-profile-contact">
            <div><Mail size={16} aria-hidden="true" /><span>{info.email || MISSING}</span></div>
            <div><Smartphone size={16} aria-hidden="true" /><span>{info.phone || MISSING}</span></div>
          </div>
        </section>

        <ProfileSection title="Thông tin tài khoản" span="main">
          <InfoTile icon={UserRound} label="Họ và tên" value={info.fullName} />
          <InfoTile icon={ShieldCheck} label="Vai trò" value={roleLabel} />
          <InfoTile icon={Mail} label="Email đăng nhập" value={info.email} />
          <InfoTile icon={Smartphone} label="Số điện thoại" value={info.phone} />
        </ProfileSection>

        <ProfileSection title="Hoạt động" span="side" columns={1}>
          <InfoTile icon={LogIn} label="Đăng nhập gần nhất" value={formatDate(info.lastLoginAt, true)} />
          <InfoTile icon={CalendarDays} label="Ngày tạo tài khoản" value={formatDate(info.createdAt)} />
        </ProfileSection>

        <section className="student-profile-section student-profile-section--full">
          <h2>Hệ thống đang quản lý</h2>
          {statsError && !statsReady
            ? <p className="student-profile-error" role="alert">Không tải được số liệu hệ thống. Hãy tải lại trang.</p>
            : <AdminKpiList adminStats={adminStats} statsReady={statsReady} onNavigate={navigate} />}
        </section>
      </div>

      <Suspense fallback={null}>
        {openModal === 'edit' && profile && (
          <AdminAccountEditModal
            onClose={closeModal}
            profile={profile}
            updateProfile={updateProfile}
            onSaved={updateCurrentUser}
          />
        )}
        {openModal === 'security' && <ChangePasswordModal isOpen onClose={closeModal} userId={userId} />}
      </Suspense>
    </main>
  );
}
