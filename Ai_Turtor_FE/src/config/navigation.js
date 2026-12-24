import {
  MessageSquare,
  BookOpen,
  ClipboardList,
  LayoutGrid,
  UploadCloud,
  Inbox,
  BarChart3,
  Users,
  GraduationCap,
  AlertTriangle,
  MessageCircle,
  BrainCircuit,
  FileText,
  House,
  RefreshCw,
  Database,
  MessageSquareHeart,
  Activity,
  ScanSearch,
  LifeBuoy,
  Presentation,
  BadgeCheck,
  ShieldCheck,
  Settings,
  School,
  MonitorCog,
} from 'lucide-react';
import { ACCOUNT_ROLES, getWorkspaceRole, normalizeAccountRole } from '../constants/roles';

// shortLabel is what the 72 px mini guide shows under the icon; it is always part of
// the full label, so the text on screen stays in the button's accessible name.

const navigationItems = [
  {
    key: 'student-dashboard',
    workspace: 'student',
    group: 'Học tập',
    label: 'Tổng quan',
    description: 'Xem nhanh các môn đang học, lớp tham gia và lối tắt học tập.',
    icon: House,
  },
  {
    key: 'student-chat',
    workspace: 'student',
    group: 'Học tập',
    label: 'Trò chuyện AI Tutor',
    shortLabel: 'AI Tutor',
    description: 'Hỏi theo môn học và xem lại lịch sử trò chuyện.',
    icon: MessageSquare,
  },
  {
    key: 'student-quizzes',
    workspace: 'student',
    group: 'Học tập',
    label: 'Quiz luyện tập',
    shortLabel: 'Quiz',
    description: 'Tạo quiz tự ôn và làm quiz được giảng viên giao.',
    icon: ClipboardList,
  },
  {
    key: 'student-escalation',
    workspace: 'student',
    group: 'Hỗ trợ',
    label: 'Hỗ trợ từ giảng viên',
    shortLabel: 'Giảng viên',
    description: 'Trao đổi câu hỏi khó và theo dõi câu trả lời chính thức.',
    icon: MessageCircle,
  },
  {
    key: 'student-feedback',
    workspace: 'student',
    group: 'Hỗ trợ',
    label: 'Góp ý trải nghiệm',
    shortLabel: 'Góp ý',
    description: 'Khảo sát 2 phút về trải nghiệm dùng AI Tutor.',
    icon: MessageSquareHeart,
  },
  {
    key: 'teacher-classes',
    workspace: 'teacher',
    allowedAccountRoles: [ACCOUNT_ROLES.TEACHER],
    group: 'Giảng dạy',
    label: 'Lớp được phân công',
    shortLabel: 'Lớp',
    description: 'Xem lớp, sinh viên và các chủ đề còn yếu.',
    icon: LayoutGrid,
  },
  {
    key: 'teacher-escalations',
    workspace: 'teacher',
    allowedAccountRoles: [ACCOUNT_ROLES.TEACHER],
    group: 'Hỗ trợ',
    label: 'Hàng chờ hỗ trợ & tri thức AI',
    shortLabel: 'Hàng chờ',
    description: 'Xử lý câu hỏi được chuyển lên và kiểm tra phản hồi AI.',
    icon: Inbox,
  },
  {
    key: 'teacher-tutoring',
    workspace: 'teacher',
    allowedAccountRoles: [ACCOUNT_ROLES.TEACHER],
    group: 'Hỗ trợ',
    label: 'Theo dõi AI Tutor',
    shortLabel: 'Theo dõi',
    description: 'Xem buổi học và truyền chỉ dẫn sư phạm theo từng sinh viên.',
    icon: BrainCircuit,
  },
  {
    key: 'teacher-expert-training',
    workspace: 'teacher',
    allowedAccountRoles: [ACCOUNT_ROLES.TEACHER],
    group: 'Chất lượng AI',
    label: 'Đánh giá bài giảng AI',
    shortLabel: 'Đánh giá',
    description: 'Nhận chương Senior giao, đặt câu hỏi theo giáo trình và chấm cách AI giảng.',
    icon: BrainCircuit,
  },
  {
    key: 'senior-v2',
    workspace: 'senior',
    allowedAccountRoles: [ACCOUNT_ROLES.SENIOR_MENTOR],
    group: 'Kiểm duyệt chuyên môn',
    label: 'Kiểm tra đánh giá AI',
    shortLabel: 'Kiểm tra',
    description: 'Mở chương từ mục lục sách, giao Teacher đánh giá bài giảng AI, duyệt kết quả rồi nạp RAG.',
    icon: BrainCircuit,
  },
  {
    key: 'senior-review',
    workspace: 'senior',
    allowedAccountRoles: [ACCOUNT_ROLES.SENIOR_MENTOR],
    group: 'Kiểm duyệt chuyên môn',
    label: 'Trung tâm kiểm duyệt',
    shortLabel: 'Kiểm duyệt',
    description: 'Xử lý phản hồi nghiêm trọng và Knowledge Candidate, không can thiệp chat lớp.',
    icon: Inbox,
  },
  {
    key: 'senior-answer-cache',
    workspace: 'senior',
    allowedAccountRoles: [ACCOUNT_ROLES.SENIOR_MENTOR],
    group: 'Kiểm duyệt chuyên môn',
    label: 'Cache chương trong RAM',
    shortLabel: 'Cache',
    description: 'Xem đoạn chương đã index được giữ trong RAM để trả lời đúng bài.',
    icon: Database,
  },
  {
    key: 'admin-dashboard',
    workspace: 'admin',
    group: 'Hệ thống',
    label: 'Tổng quan hệ thống',
    shortLabel: 'Tổng quan',
    description: 'Theo dõi trạng thái nền tảng và chẩn đoán kỹ thuật.',
    icon: BarChart3,
  },
  {
    key: 'admin-users',
    workspace: 'admin',
    group: 'Hệ thống',
    label: 'Tài khoản',
    description: 'Xem tài khoản theo từng vai trò.',
    icon: Users,
    children: [
      {
        key: 'admin-users-students',
        label: 'Sinh viên',
        description: 'Tài khoản sinh viên, kể cả tài khoản đã khóa.',
      },
      {
        key: 'admin-users-teachers',
        label: 'Giảng viên',
        description: 'Tài khoản giảng viên, kể cả tài khoản đã khóa.',
      },
      {
        key: 'admin-users-senior-mentors',
        label: 'Senior Mentor',
        description: 'Tài khoản senior mentor, kể cả tài khoản đã khóa.',
      },
      {
        key: 'admin-users-admins',
        label: 'Quản trị viên',
        description: 'Tài khoản quản trị, kể cả tài khoản đã khóa.',
      },
    ],
  },
  {
    key: 'admin-users-mentors',
    workspace: 'admin',
    group: 'Hệ thống',
    label: 'Hồ sơ giảng viên',
    shortLabel: 'Hồ sơ',
    description: 'Hồ sơ giảng viên và import dữ liệu giảng viên.',
    icon: GraduationCap,
  },
  {
    key: 'admin-users-escalations',
    workspace: 'admin',
    group: 'Hệ thống',
    label: 'Yêu cầu hỗ trợ',
    shortLabel: 'Hỗ trợ',
    description: 'Các yêu cầu hỗ trợ đang chờ xử lý.',
    icon: AlertTriangle,
  },
  {
    key: 'admin-academic-courses',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Môn học',
    description: 'Quản lý môn học.',
    icon: BookOpen,
  },
  {
    key: 'admin-academic-classes',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Lớp học phần',
    shortLabel: 'Lớp học',
    description: 'Quản lý lớp học phần và giảng viên phụ trách.',
    icon: LayoutGrid,
  },
  {
    key: 'admin-academic-enrollments',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Ghi danh',
    description: 'Ghi danh sinh viên vào lớp.',
    icon: ClipboardList,
  },
  {
    key: 'admin-academic-import',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Import sinh viên',
    shortLabel: 'Import',
    description: 'Nhập danh sách sinh viên từ tệp.',
    icon: UploadCloud,
  },
  {
    key: 'admin-academic-materials',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Học liệu',
    description: 'Học liệu dùng chung theo môn.',
    icon: FileText,
  },
  {
    key: 'admin-academic-curriculum',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Curriculum AI',
    shortLabel: 'Curriculum',
    description: 'Chỉnh curriculum guide cho AI Tutor.',
    icon: BrainCircuit,
  },
  {
    key: 'admin-academic-ai-context',
    workspace: 'admin',
    group: 'Học vụ',
    label: 'Ngữ cảnh AI',
    description: 'Markdown ngữ cảnh môn học: AI hiểu câu hỏi theo môn và từ chối câu ngoài phạm vi.',
    icon: ScanSearch,
  },
  {
    key: 'admin-reindex',
    workspace: 'admin',
    allowedAccountRoles: [ACCOUNT_ROLES.ADMIN],
    group: 'Giám sát AI',
    label: 'Reindex tài liệu',
    shortLabel: 'Reindex',
    description: 'Tạo lại chỉ mục chữ và hình ảnh cho toàn bộ học liệu trong hệ thống.',
    icon: RefreshCw,
  },
  {
    key: 'admin-indexed-notes',
    workspace: 'admin',
    allowedAccountRoles: [ACCOUNT_ROLES.ADMIN],
    group: 'Giám sát AI',
    label: 'Index Senior đã duyệt (RAG)',
    shortLabel: 'Index',
    description: 'Xem/sửa/gỡ các knowledge Senior V2 đã nạp vào Elasticsearch.',
    icon: BookOpen,
  },
  {
    key: 'admin-ai-logs',
    workspace: 'admin',
    group: 'Giám sát AI',
    label: 'Nhật ký trả lời AI',
    shortLabel: 'Nhật ký',
    description: 'Quản lý provider, thống kê runtime và lịch sử yêu cầu.',
    icon: FileText,
    children: [
      {
        key: 'admin-ai-logs-providers',
        label: 'Quản lý LLM Provider Chain',
        description: 'Thứ tự ưu tiên, model và thao tác bật tắt provider.',
      },
      {
        key: 'admin-ai-logs-stats',
        label: 'Thống kê runtime theo provider',
        description: 'Số lần gọi, thành công và cooldown của từng provider.',
      },
      {
        key: 'admin-ai-logs-history',
        label: 'Lịch sử yêu cầu',
        description: 'Nhật ký câu hỏi, câu trả lời và trạng thái xử lý.',
      },
    ],
  },
  {
    key: 'admin-ai-traces',
    workspace: 'admin',
    allowedAccountRoles: [ACCOUNT_ROLES.ADMIN],
    group: 'Giám sát AI',
    label: 'Truy vết yêu cầu AI',
    shortLabel: 'Truy vết',
    description: 'Từng câu hỏi qua pipeline AI: worker, thời gian, bước lỗi và output.',
    icon: Activity,
  },
  {
    key: 'admin-answer-cache',
    workspace: 'admin',
    allowedAccountRoles: [ACCOUNT_ROLES.ADMIN],
    group: 'Giám sát AI',
    label: 'Cache câu trả lời AI',
    shortLabel: 'Cache',
    description: 'Quản lý cache semantic: duyệt, sửa, tắt hoặc xóa câu trả lời AI đã lưu.',
    icon: Database,
  },
  {
    key: 'admin-feedback',
    workspace: 'admin',
    allowedAccountRoles: [ACCOUNT_ROLES.ADMIN],
    group: 'Giám sát AI',
    label: 'Góp ý trải nghiệm',
    shortLabel: 'Góp ý',
    description: 'Kết quả khảo sát trải nghiệm của người dùng trong đợt test.',
    icon: MessageSquareHeart,
  },
];

export const getNavigationForRole = (role) => {
  const accountRole = normalizeAccountRole(role);
  const workspace = getWorkspaceRole(accountRole);
  const items = navigationItems.filter((item) => (
    item.workspace === workspace
    && (!item.allowedAccountRoles || item.allowedAccountRoles.includes(accountRole))
  ));
  if (workspace === 'senior') {
    const order = { 'senior-review': 0, 'senior-answer-cache': 1, 'senior-v2': 2 };
    return items.sort((left, right) => (order[left.key] ?? 99) - (order[right.key] ?? 99));
  }
  return items;
};

const SECTION_ICONS = {
  'Học tập': BookOpen,
  'Hỗ trợ': LifeBuoy,
  'Giảng dạy': Presentation,
  'Chất lượng AI': BadgeCheck,
  'Kiểm duyệt chuyên môn': ShieldCheck,
  'Hệ thống': Settings,
  'Học vụ': School,
  'Giám sát AI': MonitorCog,
};

/**
 * Sections of the side guide, in menu order. The first group's pages sit at the top
 * level; every later group becomes a section that folds open under its own header.
 */
export function buildGuideSections(items) {
  const sections = [];
  const byLabel = new Map();
  for (const item of items || []) {
    const label = item.group || 'Khác';
    let section = byLabel.get(label);
    if (!section) {
      section = {
        key: `nav-section-${sections.length}`,
        label,
        icon: SECTION_ICONS[label] || LayoutGrid,
        top: sections.length === 0,
        items: [],
      };
      byLabel.set(label, section);
      sections.push(section);
    }
    section.items.push(item);
  }
  return sections;
}

export function resolveNavigationSelection(activeTab) {
  if (activeTab === 'admin-ai-logs') return 'admin-ai-logs-providers';
  if (activeTab === 'admin-users') return 'admin-users-students';
  if (activeTab === 'admin-academic') return 'admin-academic-courses';
  return activeTab || '';
}

export function findNavigationItem(items, key) {
  for (const item of items || []) {
    if (item.key === key) return item;
    const child = (item.children || []).find((entry) => entry.key === key);
    if (child) return child;
  }
  return null;
}
