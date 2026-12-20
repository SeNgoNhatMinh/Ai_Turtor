import {
  Award,
  BookOpen,
  BriefcaseBusiness,
  Building2,
  CalendarCheck,
  CalendarDays,
  ChartColumn,
  Clock,
  DoorOpen,
  FileText,
  FlaskConical,
  Flag,
  GraduationCap,
  IdCard,
  Landmark,
  Mail,
  MailPlus,
  Network,
  Presentation,
  School,
  Mars,
  Smartphone,
  UserRound,
} from 'lucide-react';
import { GENDER_OPTIONS } from '../../student/profile/studentProfileOptions';

const toOptions = (values) => values.map((value) => ({ value, label: value }));

// edit: who may change a field.
//   'account' → saved through the user profile API (phone, introduction)
//   'staff'   → the owner or an admin, via the staff profile API
//   'admin'   → admin only; the owner can read it
//   missing   → read-only
// input: 'date' | 'email' | 'phone' | 'year' | 'years' | 'long'; plain text when missing.
export const STAFF_PROFILE_SECTIONS = [
  {
    title: 'Định danh',
    span: 'full',
    fields: [
      { key: 'staffCode', label: 'Mã cán bộ', icon: IdCard },
      { key: 'fullName', label: 'Họ và tên', icon: UserRound },
      // Edited once, in the expertise section.
      { key: 'degree', label: 'Học vị', icon: GraduationCap },
      { key: 'dateOfBirth', label: 'Ngày sinh', icon: CalendarDays, edit: 'staff', input: 'date' },
      { key: 'gender', label: 'Giới tính', icon: Mars, edit: 'staff', options: GENDER_OPTIONS },
      { key: 'nationality', label: 'Quốc tịch', icon: Flag, edit: 'staff' },
    ],
  },
  {
    title: 'Công tác',
    span: 'full',
    fields: [
      { key: 'campus', label: 'Cơ sở', icon: Building2, edit: 'admin' },
      { key: 'department', label: 'Bộ môn', icon: Landmark, edit: 'admin' },
      { key: 'jobTitle', label: 'Chức danh', icon: BriefcaseBusiness, edit: 'admin' },
      {
        key: 'contractType', label: 'Loại hợp đồng', icon: FileText, edit: 'admin',
        options: toOptions(['Cơ hữu', 'Thỉnh giảng']),
      },
      { key: 'joinDate', label: 'Ngày vào trường', icon: CalendarCheck, edit: 'admin', input: 'date' },
      {
        key: 'employmentStatus', label: 'Trạng thái', icon: Award, edit: 'admin',
        options: toOptions(['Đang công tác', 'Tạm nghỉ', 'Đã nghỉ']),
      },
    ],
  },
  {
    title: 'Chuyên môn',
    span: 'full',
    fields: [
      { key: 'specialization', label: 'Chuyên ngành', icon: BookOpen, edit: 'staff' },
      {
        key: 'degree', label: 'Học vị', icon: GraduationCap, edit: 'admin',
        options: toOptions(['Cử nhân', 'Kỹ sư', 'Thạc sĩ', 'Tiến sĩ']),
      },
      { key: 'trainingInstitution', label: 'Nơi đào tạo', icon: School, edit: 'staff' },
      { key: 'graduationYear', label: 'Năm tốt nghiệp', icon: CalendarCheck, edit: 'staff', input: 'year' },
      { key: 'experienceYears', label: 'Số năm kinh nghiệm', icon: ChartColumn, edit: 'staff', input: 'years' },
      { key: 'position', label: 'Chức vụ', icon: Network, edit: 'admin' },
      { key: 'researchInterests', label: 'Hướng nghiên cứu', icon: FlaskConical, edit: 'staff' },
      { key: 'teachingSubjects', label: 'Môn giảng dạy', icon: Presentation, edit: 'staff' },
    ],
  },
  {
    title: 'Liên hệ',
    span: 'full',
    fields: [
      { key: 'email', label: 'Email trường', icon: Mail },
      { key: 'secondaryEmail', label: 'Email khác', icon: MailPlus, edit: 'staff', input: 'email' },
      { key: 'phone', label: 'Số điện thoại', icon: Smartphone, edit: 'account', input: 'phone' },
      { key: 'officeRoom', label: 'Phòng làm việc', icon: DoorOpen, edit: 'staff' },
      { key: 'officeHours', label: 'Giờ tiếp sinh viên', icon: Clock, edit: 'staff' },
    ],
  },
  {
    title: 'Giới thiệu ngắn',
    span: 'full',
    fields: [
      { key: 'bio', label: 'Nội dung giới thiệu', icon: FileText, edit: 'account', input: 'long' },
    ],
  },
];
