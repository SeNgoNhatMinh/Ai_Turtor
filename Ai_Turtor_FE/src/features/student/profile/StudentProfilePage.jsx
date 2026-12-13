import { lazy, Suspense, useMemo, useState } from 'react';
import {
  Building2,
  CalendarPlus,
  Hash,
  House,
  KeyRound,
  LogIn,
  Mail,
  Pencil,
  ShieldCheck,
  Smartphone,
} from 'lucide-react';
import { getAccountRoleLabel } from '../../../constants/roles';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import ProfileCompletion from './ProfileCompletion';
import SensitiveValue from './SensitiveValue';
import { STUDENT_PROFILE_SECTIONS } from './studentProfileFields';
import { formatDate, formatValue, splitVietnameseName } from './studentProfileFormat';
import { getProfileCompletion } from './studentProfileRules';
import { useStudentProfileDetails } from './useStudentProfileDetails';
import './StudentProfilePage.css';

const ProfileModal = lazy(() => import('../../../components/common/ProfileModal'));
const StudentProfileEditModal = lazy(() => import('./StudentProfileEditModal'));

const EMPTY_ENROLLMENTS = [];
const MISSING = '-';
const ENROLLMENT_STATUS_LABELS = {
  ACTIVE: 'Đang học',
  COMPLETED: 'Đã hoàn thành',
};

function getInitials(fullName) {
  const words = String(fullName || '').trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return 'SV';
  if (words.length === 1) return words[0].substring(0, 2).toUpperCase();
  return `${words[0][0]}${words[words.length - 1][0]}`.toUpperCase();
}

function InfoTile({ icon: Icon, label, value }) {
  return (
    <div className="student-profile-tile">
      <Icon size={17} aria-hidden="true" />
      <div>
        <span>{label}</span>
        <strong>{value || MISSING}</strong>
      </div>
    </div>
  );
}

function ProfileSection({ title, span, columns = 2, children }) {
  return (
    <section className={`student-profile-section student-profile-section--${span}`}>
      <h2>{title}</h2>
      <div className={`student-profile-tiles student-profile-tiles--${columns}`}>{children}</div>
    </section>
  );
}

export default function StudentProfilePage({ currentUser, switchTab, enrollment }) {
  const userId = currentUser?.id || currentUser?.userId;
  const { profile, isLoading, error: profileError } = useProfile(userId);
  const { details, error: detailsError } = useStudentProfileDetails(userId);
  const loadError = profileError || detailsError;
  const [openModal, setOpenModal] = useState('');
  const enrollments = enrollment?.studentEnrollments || EMPTY_ENROLLMENTS;

  const info = useMemo(() => {
    const merged = { ...currentUser, ...profile };
    // Blank detail fields must not hide account values with the same key (e.g. studentCode).
    Object.entries(details || {}).forEach(([key, value]) => {
      if (value !== null && value !== undefined && value !== '') merged[key] = value;
    });
    const activeEnrollment = enrollments.find((item) => item?.status === 'ACTIVE') || enrollments[0];
    const classNames = [...new Set(enrollments.map((item) => item?.className || item?.classId).filter(Boolean))];
    return {
      ...merged,
      ...splitVietnameseName(merged.fullName),
      studentCode: merged.studentCode || enrollments.find((item) => item?.studentCode)?.studentCode || '',
      classNames: classNames.join(', '),
      currentTerm: merged.currentTerm || activeEnrollment?.semesterId || '',
    };
  }, [currentUser, profile, details, enrollments]);
  const isActive = info.isActive !== false;
  const roleLabel = getAccountRoleLabel(info.role || 'STUDENT');

  return (
    <main className="student-profile">
      <div className="student-profile-topbar">
        <nav className="student-profile-breadcrumb" aria-label="Đường dẫn">
          <button type="button" onClick={() => switchTab?.('student-dashboard')}>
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
            <Pencil size={16} aria-hidden="true" /> Cập nhật hồ sơ sinh viên
          </button>
        </div>
      </div>

      {loadError && (
        <p className="student-profile-error" role="alert">
          {getUserFacingError(loadError, 'Không tải được hồ sơ.')} Các ô trống bên dưới có thể chưa đúng, hãy tải lại trang.
        </p>
      )}

      <div className="student-profile-grid">
        <section className="student-profile-hero student-profile-section--main" aria-label="Hồ sơ sinh viên">
          <div className="student-profile-identity">
            <div className="student-profile-avatar" aria-hidden="true">
              {info.avatarUrl ? <img src={info.avatarUrl} alt="" /> : getInitials(info.fullName)}
            </div>
            <div>
              <span className="student-profile-eyebrow">Hồ sơ sinh viên</span>
              <h1>{info.fullName || (isLoading ? 'Đang tải...' : MISSING)}</h1>
              <div className="student-profile-chips">
                {info.studentCode && (
                  <span className="student-profile-chip"><Hash size={13} aria-hidden="true" />{info.studentCode}</span>
                )}
                {info.campus && (
                  <span className="student-profile-chip"><Building2 size={13} aria-hidden="true" />{info.campus}</span>
                )}
                {info.major && <span className="student-profile-chip is-info">{info.major}</span>}
                {info.cohort && <span className="student-profile-chip">K{String(info.cohort).replace(/^k/i, '')}</span>}
                <span className="student-profile-chip">{roleLabel}</span>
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
          <ProfileCompletion completion={getProfileCompletion(info)} onEdit={() => setOpenModal('edit')} />
        )}

        {STUDENT_PROFILE_SECTIONS.map((section) => (
          <ProfileSection key={section.title} title={section.title} span={section.span} columns={section.columns}>
            {section.fields.map((field) => (
              <InfoTile
                key={field.key}
                icon={field.icon}
                label={field.label}
                value={field.sensitive
                  ? <SensitiveValue value={info[field.key]} label={field.label} />
                  : formatValue(info[field.key], field.input)}
              />
            ))}
          </ProfileSection>
        ))}

        <section className="student-profile-section student-profile-section--full">
          <h2>Học phần đang ghi danh ({enrollments.length})</h2>
          {enrollment?.isStudentEnrollmentsLoading && enrollments.length === 0 ? (
            <p className="student-profile-empty">Đang tải danh sách học phần...</p>
          ) : enrollments.length === 0 ? (
            <p className="student-profile-empty">
              <CalendarPlus size={18} aria-hidden="true" /> Chưa ghi danh học phần nào.
            </p>
          ) : (
            <div className="student-profile-table-wrap">
              <table className="student-profile-table">
                <thead>
                  <tr>
                    <th>Học kỳ</th>
                    <th>Mã môn</th>
                    <th>Tên môn</th>
                    <th>Lớp</th>
                    <th>Trạng thái</th>
                    <th>Ngày ghi danh</th>
                  </tr>
                </thead>
                <tbody>
                  {enrollments.map((item) => (
                    <tr key={item.id || `${item.courseId}-${item.classId}`}>
                      <td>{item.semesterId || MISSING}</td>
                      <td><strong>{item.courseId || MISSING}</strong></td>
                      <td>{item.courseName || MISSING}</td>
                      <td>{item.className || item.classId || MISSING}</td>
                      <td>{ENROLLMENT_STATUS_LABELS[item.status] || item.status || MISSING}</td>
                      <td>{formatDate(item.enrolledAt || item.createdAt) || MISSING}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </div>

      <Suspense fallback={null}>
        {openModal === 'edit' && (
          <StudentProfileEditModal isOpen onClose={() => setOpenModal('')} userId={userId} />
        )}
        {openModal === 'security' && (
          <ProfileModal isOpen onClose={() => setOpenModal('')} userId={userId} initialTab="security" />
        )}
      </Suspense>
    </main>
  );
}
