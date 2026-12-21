import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Alert, Button, Descriptions, Drawer, Dropdown, Input, Modal, Space, Table, Tabs, Tag,
} from 'antd';
import { KeyRound, Lock, MoreHorizontal, Pencil, Trash2, Unlock } from 'lucide-react';
import { confirmAction, confirmDanger } from '../../../components/common/confirmDialog';
import { getAccountRoleLabel } from '../../../constants/roles';
import { getUserFacingError } from '../../../services/apiClient';
import { learningStatisticsApi } from '../../../services/learningStatisticsApi';
import { LevelTag } from '../../learning-statistics/StatisticsParts';
import {
  STATISTICS_QUERY_ROOT, byNumber, byText, formatCount,
} from '../../learning-statistics/statisticsFormat';
import StaffProfileEditModal from '../../staff/profile/StaffProfileEditModal';
import StudentProfileEditModal from '../../student/profile/StudentProfileEditModal';
import { formatDate } from '../../student/profile/studentProfileFormat';
import { formatDateTime } from './courseFormat';
import { StaffProfileSections, StudentProfileSections } from './ProfileSections';

const courseColumns = [
  {
    title: 'Môn học',
    key: 'course',
    sorter: byText((row) => row.courseId),
    render: (_, row) => (
      <div className="admin-overview__name">
        <strong>{row.courseId}</strong>
        {row.courseName && <small>{row.courseName}</small>}
      </div>
    ),
  },
  { title: 'Lớp', dataIndex: 'classId', width: 90, render: (value) => value || '-' },
  { title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90, sorter: byNumber((row) => row.questionCount), render: formatCount },
  { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, sorter: byNumber((row) => row.sessionCount), render: formatCount },
  { title: 'Nhờ giảng viên', dataIndex: 'escalationCount', align: 'right', width: 120, render: formatCount },
  { title: 'Mức hiện tại', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
  { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 160, render: formatDateTime },
];

/** The courses one student studies; a click opens that course when onOpenCourse is given. */
function StudentCourses({ query, onOpenCourse }) {
  if (query.error) {
    return <Alert type="error" showIcon title={getUserFacingError(query.error, 'Không tải được môn học của sinh viên.')} />;
  }
  return (
    <>
      <Table
        rowKey={(row) => `${row.courseId}-${row.classId || ''}`}
        size="small"
        loading={query.isPending}
        columns={courseColumns}
        dataSource={query.data?.courses || []}
        pagination={false}
        scroll={{ x: 800 }}
        onRow={onOpenCourse ? (row) => ({ onClick: () => onOpenCourse(row.courseId), className: 'admin-overview__row' }) : undefined}
        locale={{ emptyText: query.isPending ? 'Đang tải...' : 'Sinh viên chưa học môn nào.' }}
      />
      {onOpenCourse && <p className="admin-overview__hint">Bấm vào một môn để xem thông tin môn học.</p>}
    </>
  );
}

function TeacherClasses({ person }) {
  if (!person.classes?.length) return <p>Chưa phụ trách lớp học phần nào.</p>;
  return (
    <Space wrap>
      {person.classes.map((name) => <Tag key={name}>{name}</Tag>)}
    </Space>
  );
}

/**
 * One person, everything about them on one drawer: account, profile and what they study or teach.
 * `person` is a row of the student, staff or admin list; actions come from usePersonActions.
 * `initialTab` picks the tab shown first ('courses' when the person is opened from a course).
 * `isSelf`: the signed-in admin's own account; locking, deleting or resetting it here would lock them out,
 * so those actions are hidden (the password is changed on "Tài khoản của tôi").
 */
export default function PersonDrawer({
  person, actions, onClose, onOpenCourse, initialTab, isSelf = false,
}) {
  const [editing, setEditing] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [reason, setReason] = useState('');
  const isStudent = Boolean(person) && (!person.role || person.role === 'STUDENT');
  const coursesQuery = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'student', person?.userId, '', ''],
    queryFn: ({ signal }) => learningStatisticsApi.student(person.userId, {}, { signal }),
    enabled: isStudent,
  });
  if (!person) return null;
  // Admin accounts have no profile record: only the account part applies.
  const isAdmin = person.role === 'ADMIN';
  const code = isStudent ? person.studentCode : person.staffCode;
  const name = person.fullName || person.email;

  const askLock = () => confirmAction({
    title: person.active ? 'Khóa tài khoản?' : 'Mở khóa tài khoản?',
    content: person.active
      ? `${name} sẽ không đăng nhập được cho đến khi được mở khóa.`
      : `${name} sẽ đăng nhập lại được.`,
    okText: person.active ? 'Khóa' : 'Mở khóa',
    onOk: () => actions.setActive(person, !person.active),
  });
  const askReset = () => confirmAction({
    title: 'Đặt lại mật khẩu?',
    content: `${name} sẽ có một mật khẩu tạm và bị đăng xuất khỏi mọi thiết bị.`,
    okText: 'Đặt lại',
    onOk: () => actions.resetPassword(person),
  });
  const askRemoveProfile = () => confirmDanger({
    title: 'Xóa hồ sơ?',
    content: `Hồ sơ của ${name} sẽ bị xóa. Tài khoản và lịch sử học vẫn giữ nguyên.`,
    okText: 'Xóa hồ sơ',
    onOk: () => actions.removeProfile(person, isStudent),
  });
  const askRemoveAccount = () => {
    setReason('');
    setRemoving(true);
  };
  const removeAccount = async () => {
    const done = await actions.removeAccount(person, reason.trim());
    if (done) {
      setRemoving(false);
      onClose();
    }
  };

  const moreItems = [
    !isAdmin && { key: 'profile', label: 'Xóa hồ sơ', icon: <Trash2 size={14} />, disabled: !person.hasProfile },
    { key: 'account', label: 'Xóa tài khoản', icon: <Trash2 size={14} />, danger: true },
  ].filter(Boolean);
  const onMore = ({ key }) => (key === 'profile' ? askRemoveProfile() : askRemoveAccount());

  const tabs = [
    {
      key: 'account',
      label: 'Tài khoản',
      children: (
        <Descriptions
          bordered
          size="small"
          column={1}
          items={[
            !isAdmin && { key: 'code', label: isStudent ? 'MSSV' : 'Mã nhân sự', children: code || '-' },
            { key: 'name', label: 'Họ và tên', children: person.fullName || '-' },
            { key: 'email', label: 'Email đăng nhập', children: person.email || '-' },
            { key: 'role', label: 'Vai trò', children: getAccountRoleLabel(person.role || 'STUDENT') },
            {
              key: 'status',
              label: 'Trạng thái',
              children: person.active ? <Tag color="green">Đang hoạt động</Tag> : <Tag color="red">Đã khóa</Tag>,
            },
            !isAdmin && {
              key: 'profile',
              label: 'Hồ sơ',
              children: person.hasProfile ? <Tag color="green">Đã có</Tag> : <Tag>Chưa có</Tag>,
            },
            { key: 'created', label: 'Ngày tạo tài khoản', children: formatDateTime(person.accountCreatedAt) },
            { key: 'login', label: 'Đăng nhập gần nhất', children: formatDateTime(person.lastLoginAt) },
            !isAdmin && { key: 'updated', label: 'Hồ sơ cập nhật', children: formatDate(person.updatedAt, true) || '-' },
          ].filter(Boolean)}
        />
      ),
    },
    !isAdmin && {
      key: 'profile',
      label: 'Hồ sơ',
      children: isStudent ? <StudentProfileSections row={person} /> : <StaffProfileSections row={person} />,
    },
    isStudent
      ? {
        key: 'courses',
        label: coursesQuery.data ? `Môn học (${formatCount(coursesQuery.data.courses?.length)})` : 'Môn học',
        children: <StudentCourses query={coursesQuery} onOpenCourse={onOpenCourse} />,
      }
      : person.role === 'TEACHER'
        ? { key: 'classes', label: 'Lớp phụ trách', children: <TeacherClasses person={person} /> }
        : null,
  ].filter(Boolean);

  return (
    <>
      <Drawer
        open
        size={900}
        onClose={onClose}
        title={(
          <Space wrap size={8}>
            <span>{name}</span>
            {code && <Tag>{code}</Tag>}
            {!person.active && <Tag color="red">Đã khóa</Tag>}
            {isSelf && <Tag color="blue">Tài khoản của bạn</Tag>}
          </Space>
        )}
        extra={(
          <Space wrap>
            {!isAdmin && (
              <Button type="primary" icon={<Pencil size={14} />} onClick={() => setEditing(true)}>
                {person.hasProfile ? 'Sửa hồ sơ' : 'Tạo hồ sơ'}
              </Button>
            )}
            {!isSelf && (
              <>
                <Button
                  icon={person.active ? <Lock size={14} /> : <Unlock size={14} />}
                  loading={actions.busy === 'active'}
                  onClick={askLock}
                >
                  {person.active ? 'Khóa' : 'Mở khóa'}
                </Button>
                <Button icon={<KeyRound size={14} />} loading={actions.busy === 'password'} onClick={askReset}>
                  Đặt lại mật khẩu
                </Button>
                <Dropdown menu={{ items: moreItems, onClick: onMore }} trigger={['click']}>
                  <Button aria-label="Thao tác khác" icon={<MoreHorizontal size={16} />} />
                </Dropdown>
              </>
            )}
          </Space>
        )}
      >
        <Tabs items={tabs} defaultActiveKey={tabs.some((tab) => tab.key === initialTab) ? initialTab : undefined} />
      </Drawer>
      <Modal
        open={removing}
        title="Xóa tài khoản?"
        okText="Xóa tài khoản"
        okButtonProps={{ danger: true, loading: actions.busy === 'account' }}
        cancelText="Hủy"
        onOk={removeAccount}
        onCancel={() => setRemoving(false)}
        destroyOnHidden
      >
        <p>
          {name} sẽ không đăng nhập được nữa. Họ tên, email và mật khẩu bị xóa hẳn, không khôi phục được;
          lịch sử học và dạy vẫn được giữ. Muốn tạm ngừng, hãy dùng Khóa.
        </p>
        <Input.TextArea
          aria-label="Lý do xóa"
          placeholder="Lý do xóa (không bắt buộc), ví dụ: thôi học, nghỉ việc"
          maxLength={300}
          showCount
          autoSize={{ minRows: 2, maxRows: 4 }}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
        />
      </Modal>
      {editing && isStudent && (
        <StudentProfileEditModal isOpen isAdmin userId={person.userId} onClose={() => setEditing(false)} />
      )}
      {editing && !isStudent && (
        <StaffProfileEditModal isOpen isAdmin userId={person.userId} onClose={() => setEditing(false)} />
      )}
    </>
  );
}
