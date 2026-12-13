import {
  ArrowLeftRight,
  Award,
  BookOpen,
  Bookmark,
  Briefcase,
  Building,
  Building2,
  CalendarCheck,
  CalendarDays,
  CalendarX,
  ChartColumn,
  Clock,
  CreditCard,
  FileBadge,
  FileText,
  Flag,
  HeartHandshake,
  HeartPulse,
  Hospital,
  House,
  IdCard,
  Landmark,
  ListChecks,
  Mail,
  MailPlus,
  Map,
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
// input: 'date' | 'yesNo' | 'email' | 'phone' | 'idNumber'; plain text when missing.
// sensitive: masked until the reader asks to see it.
// notBefore: key of the date this one must not come before.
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
      {
        key: 'parentShareConsent',
        label: 'Đồng ý chia sẻ thông tin với phụ huynh',
        icon: HeartHandshake,
        edit: 'admin',
        input: 'yesNo',
      },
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
    span: 'half',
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
  {
    title: 'CMND / Hộ chiếu',
    span: 'half',
    fields: [
      { key: 'idNumber', label: 'CMND/CCCD', icon: CreditCard, edit: 'student', input: 'idNumber', sensitive: true },
      { key: 'idIssuedDate', label: 'Ngày cấp', icon: CalendarDays, edit: 'student', input: 'date' },
      { key: 'idIssuedPlace', label: 'Nơi cấp', icon: Map, edit: 'student' },
      { key: 'passportNumber', label: 'Hộ chiếu', icon: FileBadge, edit: 'admin' },
      { key: 'passportExpiry', label: 'Hết hạn HC', icon: CalendarX, edit: 'admin', input: 'date' },
    ],
  },
  {
    title: 'Phụ huynh',
    span: 'half',
    fields: [
      { key: 'parentName', label: 'Họ tên PH', icon: Users, edit: 'admin' },
      { key: 'parentJob', label: 'Nghề', icon: Briefcase, edit: 'admin' },
      { key: 'parentWorkplace', label: 'Nơi làm việc', icon: Building2, edit: 'admin' },
      { key: 'parentPhone', label: 'Điện thoại PH', icon: Phone, edit: 'admin', input: 'phone' },
      { key: 'parentEmail', label: 'Email PH', icon: Mail, edit: 'admin', input: 'email' },
      { key: 'parentAddress', label: 'Địa chỉ PH', icon: House, edit: 'admin' },
    ],
  },
  {
    title: 'Bảo hiểm y tế',
    span: 'half',
    fields: [
      { key: 'healthInsuranceCode', label: 'Mã BHYT', icon: HeartPulse, edit: 'student' },
      { key: 'healthInsuranceHospital', label: 'Cơ sở khám chữa bệnh', icon: Hospital, edit: 'student' },
      { key: 'healthInsuranceFrom', label: 'Hiệu lực từ', icon: CalendarDays, edit: 'student', input: 'date' },
      {
        key: 'healthInsuranceTo',
        label: 'Hết hiệu lực',
        icon: CalendarX,
        edit: 'student',
        input: 'date',
        notBefore: 'healthInsuranceFrom',
        notBeforeMessage: 'Ngày hết hiệu lực không được trước ngày hiệu lực',
      },
    ],
  },
];
