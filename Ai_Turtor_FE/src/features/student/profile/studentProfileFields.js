import {
  ArrowLeftRight,
  Award,
  BookOpen,
  Bookmark,
  Building,
  Building2,
  CalendarCheck,
  CalendarDays,
  ChartColumn,
  Clock,
  FileText,
  Flag,
  House,
  IdCard,
  Landmark,
  ListChecks,
  Mail,
  MailPlus,
  MapPin,
  Mars,
  Phone,
  RefreshCw,
  Smartphone,
  Smile,
  Sparkles,
  User,
  UserRound,
  Users,
} from 'lucide-react';
import { CITY_OPTIONS, ETHNICITY_OPTIONS, GENDER_OPTIONS, RELIGION_OPTIONS } from './studentProfileOptions';

// edit: who may change a field.
//   'account' → saved through the user profile API (name, phone, address, city)
//   'student' → the student or an admin, via the student profile API
//   'admin'   → admin only; the student can read it
//   missing   → read-only or derived
// options: choices of a drop-down field.
// input: 'date' | 'email' | 'phone'; plain text when missing.
export const STUDENT_PROFILE_SECTIONS = [
  {
    title: 'Định danh',
    span: 'main',
    fields: [
      { key: 'studentCode', label: 'MSSV', icon: IdCard },
      { key: 'lastName', label: 'Họ', icon: User },
      { key: 'middleName', label: 'Đệm', icon: Smile },
      { key: 'firstName', label: 'Tên', icon: UserRound },
      { key: 'dateOfBirth', label: 'Ngày sinh', icon: CalendarDays, edit: 'student', input: 'date' },
      { key: 'gender', label: 'Giới tính', icon: Mars, edit: 'student', options: GENDER_OPTIONS },
      { key: 'ethnicity', label: 'Dân tộc', icon: Users, edit: 'student', options: ETHNICITY_OPTIONS },
      { key: 'religion', label: 'Tôn giáo', icon: Sparkles, edit: 'student', options: RELIGION_OPTIONS },
      { key: 'nationality', label: 'Quốc tịch', icon: Flag, edit: 'student' },
    ],
  },
  {
    title: 'Khác',
    span: 'side',
    columns: 1,
    fields: [
      { key: 'campus', label: 'Cơ sở', icon: Building2, edit: 'admin' },
      { key: 'createdAt', label: 'Ngày tạo', icon: Clock, input: 'date' },
      { key: 'updatedAt', label: 'Ngày cập nhật', icon: RefreshCw, input: 'date' },
    ],
  },
  {
    title: 'Học thuật',
    span: 'full',
    fields: [
      { key: 'major', label: 'Ngành', icon: BookOpen, edit: 'admin' },
      { key: 'specialization', label: 'Chuyên ngành', icon: Bookmark, edit: 'admin' },
      { key: 'cohort', label: 'Khóa', icon: ChartColumn, edit: 'admin' },
      { key: 'classNames', label: 'Lớp', icon: Users },
      { key: 'programCode', label: 'Mã chương trình', icon: ListChecks, edit: 'admin' },
      { key: 'programDescription', label: 'Mô tả', icon: FileText, edit: 'admin' },
      { key: 'currentTerm', label: 'Kỳ hiện tại', icon: Clock, edit: 'admin' },
      { key: 'trainingSystem', label: 'Hệ đào tạo', icon: Landmark, edit: 'admin' },
      { key: 'academicStatus', label: 'Trạng thái', icon: Award, edit: 'admin' },
      { key: 'enrollmentStatus', label: 'Trạng thái vào/ra', icon: ArrowLeftRight, edit: 'admin' },
      { key: 'startTerm', label: 'Khởi tạo kỳ', icon: CalendarCheck, edit: 'admin' },
    ],
  },
  {
    title: 'Cá nhân & liên hệ',
    span: 'full',
    fields: [
      { key: 'email', label: 'Email', icon: Mail },
      { key: 'secondaryEmail', label: 'Email khác', icon: MailPlus, edit: 'admin', input: 'email' },
      { key: 'phone', label: 'Số điện thoại', icon: Smartphone, edit: 'account', input: 'phone' },
      { key: 'homePhone', label: 'Điện thoại nhà', icon: Phone, edit: 'admin', input: 'phone' },
      { key: 'address', label: 'Địa chỉ theo sổ hộ khẩu', icon: MapPin, edit: 'account' },
      { key: 'city', label: 'Tỉnh/TP', icon: Building, edit: 'account', options: CITY_OPTIONS },
      { key: 'ward', label: 'Phường/Xã', icon: House, edit: 'student' },
    ],
  },
];
