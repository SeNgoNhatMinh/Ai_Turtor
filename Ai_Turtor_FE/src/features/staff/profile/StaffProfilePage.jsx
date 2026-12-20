import { lazy, Suspense, useState } from 'react';
import {
  Building2, Hash, House, KeyRound, LogIn, Mail, Pencil, ShieldCheck, Smartphone,
} from 'lucide-react';
import { getAccountRoleLabel } from '../../../constants/roles';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import { InfoTile, ProfileSection } from '../../profile/ProfileTiles';
import ProfileCompletion from '../../student/profile/ProfileCompletion';
import { formatDate, formatValue, getInitials } from '../../student/profile/studentProfileFormat';
import { getProfileCompletion } from '../../student/profile/studentProfileRules';
import { STAFF_PROFILE_SECTIONS } from './staffProfileFields';
import StaffWorkSummary from './StaffWorkSummary';
import { useStaffProfileDetails } from './useStaffProfileDetails';

const ChangePasswordModal = lazy(() => import('../../../components/common/ChangePasswordModal'));
const StaffProfileEditModal = lazy(() => import('./StaffProfileEditModal'));

const MISSING = '-';

/** Profile page of a teacher or a senior mentor. Only the work summary at the end differs. */
export default function StaffProfilePage({ currentUser, switchTab, homeTab }) {
  const userId = currentUser?.id || currentUser?.userId;
  const { profile, isLoading, error: profileError } = useProfile(userId);
  const { details, error: detailsError } = useStaffProfileDetails(userId);
  const loadError = profileError || detailsError;
  const [openModal, setOpenModal] = useState('');

  const info = { ...currentUser, ...profile, ...details };
  const isActive = info.isActive !== false;
  const roleLabel = getAccountRoleLabel(profile?.role || currentUser?.originalRole || currentUser?.role);

  return (
    <main className="student-profile">
      <div className="student-profile-topbar">
        <nav className="student-profile-breadcrumb" aria-label="Đường dẫn">
          <button type="button" onClick={() => switchTab?.(homeTab)}>
            <House size={15} aria-hidden="true" /> Trang chủ
          </button>
          <span aria-hidden="true">/</span>
          <strong>Thông tin cá nhân</strong>
        </nav>
        <div className="student-profile-actions">
          <button type="button" className="student-profile-secondary" onClick={() => setOpenModal('security')}>
            <KeyRound size={16} aria-hidden="true" /> Đổi mật khẩu
          </button>
          <button type="button" className="student-profile-edit" onClick={() => setOpenModal('edit')}>
            <Pencil size={16} aria-hidden="true" /> Cập nhật hồ sơ
          </button>
        </div>
      </div>

      {loadError && (
        <p className="student-profile-error" role="alert">
          {getUserFacingError(loadError, 'Không tải được hồ sơ.')} Các ô trống bên dưới có thể chưa đúng, hãy tải lại trang.
        </p>
      )}

      <div className="student-profile-grid">
        <section className="student-profile-hero student-profile-section--main" aria-label={`Hồ sơ ${roleLabel}`}>
          <div className="student-profile-identity">
            <div className="student-profile-avatar" aria-hidden="true">
              {info.avatarUrl ? <img src={info.avatarUrl} alt="" /> : getInitials(info.fullName)}
            </div>
            <div>
              <span className="student-profile-eyebrow">Hồ sơ {roleLabel}</span>
              <h1>{info.fullName || (isLoading ? 'Đang tải...' : MISSING)}</h1>
              <div className="student-profile-chips">
                {info.staffCode && (
                  <span className="student-profile-chip"><Hash size={13} aria-hidden="true" />{info.staffCode}</span>
                )}
                {info.campus && (
                  <span className="student-profile-chip"><Building2 size={13} aria-hidden="true" />{info.campus}</span>
                )}
                {info.department && <span className="student-profile-chip is-info">{info.department}</span>}
                {info.position && <span className="student-profile-chip is-info">{info.position}</span>}
                {info.degree && <span className="student-profile-chip">{info.degree}</span>}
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

        <ProfileSection title="Tài khoản" span="side" columns={1}>
          <InfoTile icon={ShieldCheck} label="Vai trò" value={roleLabel} />
          <InfoTile icon={LogIn} label="Đăng nhập gần nhất" value={formatDate(info.lastLoginAt, true)} />
        </ProfileSection>

        {/* Counted only on loaded data, so a failed request never reads as an empty profile. */}
        {profile && details && (
          <ProfileCompletion
            completion={getProfileCompletion(info, STAFF_PROFILE_SECTIONS, ['staff', 'account'])}
            onEdit={() => setOpenModal('edit')}
          />
        )}

        {STAFF_PROFILE_SECTIONS.map((section) => (
          <ProfileSection key={section.title} title={section.title} span={section.span}>
            {section.fields.map((field) => (field.input === 'long' ? (
              <p key={field.key} className="student-profile-text">{info[field.key] || 'Chưa có nội dung.'}</p>
            ) : (
              <InfoTile
                key={field.key}
                icon={field.icon}
                label={field.label}
                value={formatValue(info[field.key], field.input)}
              />
            )))}
          </ProfileSection>
        ))}

        <StaffWorkSummary userId={userId} />
      </div>

      <Suspense fallback={null}>
        {openModal === 'edit' && (
          <StaffProfileEditModal isOpen onClose={() => setOpenModal('')} userId={userId} />
        )}
        {openModal === 'security' && (
          <ChangePasswordModal isOpen onClose={() => setOpenModal('')} userId={userId} />
        )}
      </Suspense>
    </main>
  );
}
