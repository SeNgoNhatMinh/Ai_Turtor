import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Modal, Select, Space, Table, Tag, Tooltip, message,
} from 'antd';
import { ArrowLeftRight, Plus } from 'lucide-react';
import StatusLabel from '../../../components/common/StatusLabel';
import { getUserFacingError } from '../../../services/apiClient';
import { assignClassTeacher, teachingLoadApi } from '../../../services/adminManagementApi';
import { STATISTICS_QUERY_ROOT, formatCount } from '../../learning-statistics/statisticsFormat';
import { TEACHING_PROBLEMS } from '../management/managementFormat';
import { TEACHING_LOAD_KEY } from '../management/managementQueries';
import CourseClassesDrawer from './CourseClassesDrawer';

const CLOSED = ['COMPLETED', 'INACTIVE'];
const classKey = (row) => `${row.courseId}/${row.classId}`;
const className = (row) => `${row.courseId} · ${row.classId}`;
const teacherLabel = (teacher) => teacher.name || teacher.email || teacher.teacherId;

/**
 * Pick a class to give to this teacher (mode 'assign'), or a teacher to take one of their classes (mode 'move').
 * A class always keeps one teacher, so "taking a class away" is a move to someone else.
 */
function ChangeModal({
  mode, person, row, classes, teachers, onDone, onClose,
}) {
  const [choice, setChoice] = useState();
  const [busy, setBusy] = useState(false);
  const personName = person.fullName || person.email;
  const isAssign = mode === 'assign';
  const pickedClass = isAssign ? classes.find((item) => classKey(item) === choice) : row;
  const pickedTeacher = isAssign
    ? { teacherId: person.userId, name: person.fullName, email: person.email }
    : teachers.find((item) => item.teacherId === choice);

  const save = async () => {
    if (!pickedClass || !pickedTeacher) return;
    setBusy(true);
    try {
      await assignClassTeacher(pickedClass.courseId, pickedClass.classId, pickedTeacher);
      message.success(isAssign
        ? `Đã giao lớp ${className(pickedClass)} cho ${personName}.`
        : `Đã chuyển lớp ${className(pickedClass)} cho ${teacherLabel(pickedTeacher)}.`);
      await onDone();
      onClose();
    } catch (error) {
      message.error(getUserFacingError(error, isAssign ? 'Không giao được lớp.' : 'Không chuyển được lớp.'));
    } finally {
      setBusy(false);
    }
  };

  const freeClasses = classes.filter((item) => item.problem);
  const takenClasses = classes.filter((item) => !item.problem);
  const classOption = (item) => ({
    value: classKey(item),
    label: [
      className(item),
      item.semesterId,
      item.problem ? TEACHING_PROBLEMS[item.problem] : `đang do ${item.teacherName || 'giảng viên khác'} dạy`,
    ].filter(Boolean).join(', '),
  });

  return (
    <Modal
      open
      title={isAssign ? `Giao thêm lớp cho ${personName}` : `Chuyển lớp ${className(row)}`}
      okText={isAssign ? 'Giao lớp' : 'Chuyển lớp'}
      cancelText="Hủy"
      okButtonProps={{ disabled: !choice, loading: busy }}
      onOk={save}
      onCancel={onClose}
      destroyOnHidden
    >
      <Space orientation="vertical" size={12} style={{ width: '100%' }}>
        {isAssign ? (
          <Select
            showSearch
            optionFilterProp="label"
            placeholder="Chọn lớp học phần"
            aria-label="Chọn lớp học phần"
            style={{ width: '100%' }}
            value={choice}
            onChange={setChoice}
            notFoundContent="Không có lớp nào để giao."
            options={[
              freeClasses.length && { label: 'Lớp cần giảng viên', options: freeClasses.map(classOption) },
              takenClasses.length && { label: 'Lớp đã có giảng viên', options: takenClasses.map(classOption) },
            ].filter(Boolean)}
          />
        ) : (
          <Select
            showSearch
            optionFilterProp="label"
            placeholder="Chọn giảng viên nhận lớp"
            aria-label="Chọn giảng viên nhận lớp"
            style={{ width: '100%' }}
            value={choice}
            onChange={setChoice}
            notFoundContent="Không có giảng viên nào khác."
            options={teachers.map((teacher) => ({
              value: teacher.teacherId,
              label: `${teacherLabel(teacher)} (${teacher.classCount} lớp)`,
            }))}
          />
        )}
        {isAssign && pickedClass && !pickedClass.problem && (
          <Alert
            type="warning"
            showIcon
            title={`Lớp này đang do ${pickedClass.teacherName || 'giảng viên khác'} dạy. Sau khi giao, người đó không còn phụ trách lớp này.`}
          />
        )}
        {!isAssign && pickedTeacher && (
          <Alert
            type="info"
            showIcon
            title={`${formatCount(row.studentCount)} sinh viên của lớp sẽ chuyển sang ${teacherLabel(pickedTeacher)} phụ trách.`}
          />
        )}
      </Space>
    </Modal>
  );
}

/**
 * A class matched to this teacher only by email (an old teacherId such as "TEACHER_A"): the teacher's own pages
 * look classes up by account id, so they do not see it until the id is written again.
 */
function FixLinkButton({ row, person, onDone }) {
  const [busy, setBusy] = useState(false);
  const fix = async () => {
    setBusy(true);
    try {
      await assignClassTeacher(row.courseId, row.classId, { teacherId: person.userId, name: person.fullName, email: person.email });
      message.success(`Đã sửa mã giảng viên của lớp ${className(row)}.`);
      await onDone();
    } catch (error) {
      message.error(getUserFacingError(error, 'Không sửa được mã giảng viên.'));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Button size="small" loading={busy} onClick={fix} aria-label={`Sửa mã giảng viên của lớp ${className(row)}`}>
      Sửa mã
    </Button>
  );
}

/** "Lớp phụ trách" of one teacher: the classes they teach, give them another class, or move a class to someone else. */
export default function TeacherClassesTab({ person }) {
  const queryClient = useQueryClient();
  const [change, setChange] = useState(null);
  const [opened, setOpened] = useState(null);
  const load = useQuery({
    queryKey: [...TEACHING_LOAD_KEY, '', true],
    queryFn: ({ signal }) => teachingLoadApi.get({ includeClosed: true }, { signal }),
  });
  const data = load.data;
  const me = (data?.teachers || []).find((teacher) => teacher.teacherId === person.userId);
  // Classes recorded for this teacher that the load cannot count as taught (for example while the account is locked).
  const flagged = (data?.classesWithoutTeacher || []).filter((row) => row.teacherId === person.userId);
  const own = [...(me?.classes || []), ...flagged];
  const others = (data?.teachers || [])
    .filter((teacher) => teacher.teacherId !== person.userId)
    .flatMap((teacher) => teacher.classes.map((row) => ({ ...row, teacherName: teacher.name || teacher.email })));
  const assignable = [
    ...(data?.classesWithoutTeacher || []).filter((row) => row.teacherId !== person.userId),
    ...others,
  ].filter((row) => !CLOSED.includes(String(row.status || '').toUpperCase()))
    .sort((a, b) => classKey(a).localeCompare(classKey(b)));
  // Every class of every teacher, for the course drawer.
  const allClasses = [
    ...(data?.teachers || []).flatMap((teacher) => teacher.classes.map((row) => ({ ...row, teacherName: teacher.name || teacher.email }))),
    ...(data?.classesWithoutTeacher || []),
  ].sort((a, b) => classKey(a).localeCompare(classKey(b)));
  const open = (row) => setOpened({ course: { courseId: row.courseId, courseName: row.courseName }, classId: row.classId });
  const receivers = (data?.teachers || [])
    .filter((teacher) => teacher.role === 'TEACHER' && teacher.teacherId !== person.userId);

  const refresh = () => Promise.all([
    queryClient.invalidateQueries({ queryKey: TEACHING_LOAD_KEY }),
    queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] }),
    queryClient.invalidateQueries({ queryKey: ['admin', 'academic', 'class-sections'] }),
  ]);

  if (load.error) {
    return <Alert type="error" showIcon title={getUserFacingError(load.error, 'Không tải được lớp phụ trách.')} />;
  }

  const students = own.reduce((sum, row) => sum + Number(row.studentCount || 0), 0);
  const addButton = (
    <Button
      type="primary"
      icon={<Plus size={14} />}
      disabled={!person.active || load.isPending}
      onClick={() => setChange({ mode: 'assign' })}
    >
      Giao thêm lớp
    </Button>
  );

  return (
    <Space orientation="vertical" size={12} style={{ width: '100%' }}>
      <div className="admin-overview__tab-bar">
        <span>
          {load.isPending ? 'Đang tải...' : `${formatCount(own.length)} lớp, ${formatCount(students)} sinh viên`}
        </span>
        {person.active ? addButton : <Tooltip title="Tài khoản đang bị khóa, mở khóa trước khi giao lớp.">{addButton}</Tooltip>}
      </div>
      <Table
        rowKey={classKey}
        size="small"
        loading={load.isPending}
        dataSource={own}
        pagination={own.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
        locale={{ emptyText: load.isPending ? 'Đang tải...' : 'Chưa phụ trách lớp học phần nào.' }}
        columns={[
          {
            title: 'Môn học',
            key: 'course',
            render: (_, row) => (
              <button
                type="button"
                className="admin-overview__link admin-overview__name"
                aria-label={`Xem các lớp của môn ${row.courseId}`}
                onClick={() => open(row)}
              >
                <strong>{row.courseId}</strong>
                {row.courseName && <small>{row.courseName}</small>}
              </button>
            ),
          },
          {
            title: 'Lớp',
            dataIndex: 'classId',
            width: 130,
            render: (value, row) => (
              <button
                type="button"
                className="admin-overview__link"
                aria-label={`Xem sinh viên lớp ${value} môn ${row.courseId}`}
                onClick={() => open(row)}
              >
                {value}
              </button>
            ),
          },
          { title: 'Học kỳ', dataIndex: 'semesterId', width: 110, render: (value) => value || '-' },
          {
            title: 'Trạng thái',
            dataIndex: 'status',
            width: 170,
            render: (value, row) => (
              <Space orientation="vertical" size={2}>
                <StatusLabel status={value || 'ACTIVE'} />
                {row.problem && <Tag color="warning">{TEACHING_PROBLEMS[row.problem] || row.problem}</Tag>}
                {!row.problem && row.teacherId !== person.userId && (
                  <Tooltip title={`Lớp ghi mã giảng viên cũ (${row.teacherId || 'trống'}), chỉ khớp theo email. Giảng viên chưa thấy lớp này trên trang của mình.`}>
                    <Tag color="warning">Mã giảng viên cũ</Tag>
                  </Tooltip>
                )}
              </Space>
            ),
          },
          { title: 'Số SV', dataIndex: 'studentCount', width: 80, align: 'right', render: formatCount },
          {
            title: '',
            key: 'actions',
            width: 130,
            render: (_, row) => (
              <Space orientation="vertical" size={4}>
                {!row.problem && row.teacherId !== person.userId && <FixLinkButton row={row} person={person} onDone={refresh} />}
                <Button
                  size="small"
                  icon={<ArrowLeftRight size={14} />}
                  aria-label={`Chuyển lớp ${className(row)} cho giảng viên khác`}
                  onClick={() => setChange({ mode: 'move', row })}
                >
                  Chuyển lớp
                </Button>
              </Space>
            ),
          },
        ]}
      />
      <p className="admin-overview__hint">
        Bấm vào môn hoặc lớp để xem các lớp của môn và sinh viên của lớp. Mỗi lớp luôn cần một giảng viên. Muốn bỏ một lớp khỏi giảng viên này thì chuyển lớp cho giảng viên khác.
        Tạo hoặc xóa lớp ở Học vụ, mục Lớp học phần.
      </p>
      {opened && (
        <CourseClassesDrawer
          course={opened.course}
          classes={allClasses.filter((row) => row.courseId === opened.course.courseId)}
          initialClassId={opened.classId}
          onClose={() => setOpened(null)}
        />
      )}
      {change && (
        <ChangeModal
          mode={change.mode}
          row={change.row}
          person={person}
          classes={assignable}
          teachers={receivers}
          onDone={refresh}
          onClose={() => setChange(null)}
        />
      )}
    </Space>
  );
}
