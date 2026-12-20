import { AlertTriangle, ArrowUpRight, GraduationCap, Library, Users } from 'lucide-react';
import './AdminDashboard.css';

const KPIS = [
  { key: 'users', label: 'Tài khoản', hint: 'Sinh viên, giảng viên, Senior Mentor, quản trị', icon: Users, tone: 'orange', to: '/admin/accounts', value: (s) => s.users ?? s.totalUsers },
  { key: 'mentors', label: 'Giảng viên nhận hỗ trợ', hint: 'Được giao câu hỏi sinh viên gửi lên', icon: GraduationCap, tone: 'green', to: '/admin/users/mentors', value: (s) => s.mentors },
  { key: 'courses', label: 'Môn học', hint: 'Môn đang được quản lý', icon: Library, tone: 'blue', to: '/admin/academic/courses', value: (s) => s.courses ?? s.totalCourses },
  { key: 'escalations', label: 'Yêu cầu hỗ trợ', hint: 'Câu hỏi sinh viên gửi giảng viên', icon: AlertTriangle, tone: 'amber', to: '/admin/users/escalations', value: (s) => s.escalations },
];

function formatCount(value) {
  const number = Number(value);
  return Number.isFinite(number) ? number.toLocaleString('vi-VN') : '0';
}

/** System totals; the account, teacher and course cards open the matching tab of the accounts page. Used on the dashboard and on the admin account page. */
export default function AdminKpiList({ adminStats = {}, statsReady = true, onNavigate }) {
  return (
    <ul className="admin-home__kpis">
      {KPIS.map((kpi) => {
        const Icon = kpi.icon;
        return (
          <li key={kpi.key}>
            <button
              type="button"
              className={`admin-kpi admin-kpi--${kpi.tone}`}
              onClick={() => onNavigate?.(kpi.to)}
              aria-label={`${kpi.label}: mở danh sách`}
            >
              <span className="admin-kpi__icon"><Icon size={18} aria-hidden /></span>
              <span className="admin-kpi__label">{kpi.label}</span>
              <span className="admin-kpi__value admin-num">
                {statsReady ? formatCount(kpi.value(adminStats)) : '—'}
              </span>
              <span className="admin-kpi__hint">{kpi.hint}</span>
              <ArrowUpRight size={16} className="admin-kpi__arrow" aria-hidden />
            </button>
          </li>
        );
      })}
    </ul>
  );
}
