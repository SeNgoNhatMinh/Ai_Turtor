import { useMemo, useState } from 'react';
import { Drawer } from 'antd';
import { GraduationCap, RefreshCw, Users } from 'lucide-react';
import { findTeacherClass, getClassOptionValue } from '../shared/teacherUtils';
import { classIdMatches } from '../../../utils/academicIds';
import { getPersonDisplayName } from '../../../utils/displayNames';
import { DataTable } from '../../../components/common/DataTable';
import TeacherTopicInsights from './TeacherTopicInsights';

function TeacherClassesTab({
  teacherId,
  courseId,
  classId,
  setClassId,
  onSelectClass,
  classesList = [],
  teacherStudents = [],
  teacherDashboardLoading,
  classesLoading,
  studentsLoading,
  loadTeacherDashboard,
  triggerToast,
}) {
  const [rosterOpen, setRosterOpen] = useState(false);
  const [rosterClassId, setRosterClassId] = useState('');
  const [insightRefresh, setInsightRefresh] = useState(0);

  const currentClass = findTeacherClass(classesList, classId);
  const rosterClass = findTeacherClass(classesList, rosterClassId) || currentClass;
  const rosterStudents = rosterClass?.students?.length
    ? rosterClass.students
    : (classIdMatches(getClassOptionValue(rosterClass), classId) ? teacherStudents : []);

  const openClassRoster = (item) => {
    const nextClassId = getClassOptionValue(item);
    setRosterClassId(nextClassId);
    setRosterOpen(true);
    if (onSelectClass) onSelectClass(item);
    else setClassId?.(nextClassId);
  };
  const studentColumns = useMemo(() => [
    {
      header: 'Sinh viên',
      accessorKey: 'fullName',
      cell: ({ row }) => {
        const displayName = getPersonDisplayName(row.original, 'Sinh viên');
        return (
          <div className="entity-name-cell">
            <strong>{displayName}</strong>
            {displayName === 'Sinh viên' && row.original.studentId ? (
              <span>{row.original.studentId}</span>
            ) : null}
          </div>
        );
      },
    },
    {
      header: 'Email',
      accessorKey: 'email',
      cell: ({ row }) => row.original.email || row.original.studentEmail || '-',
    },
    {
      header: 'Trạng thái học',
      accessorKey: 'status',
      cell: ({ row }) => <span className="badge active-badge">{row.original.status || 'Đang học'}</span>,
    },
    {
      header: 'Chủ đề còn yếu',
      accessorKey: 'weakTopics',
      cell: ({ row }) => (row.original.weakTopics || []).length
        ? (row.original.weakTopics || []).map((topic, index) => (
          <span key={`${topic}-${index}`} className="tag-weak">{topic}</span>
        ))
        : <span className="tag-healthy">Chưa ghi nhận điểm yếu</span>,
    },
  ], []);

  return (
    <div className="teacher-classes-grid">
      <section className="glass-card teacher-classes-panel">
        <div className="teacher-panel-header">
          <div>
            <h3>Lớp được phân công</h3>
            <p>{classesList.length ? `${classesList.length} lớp · bấm vào lớp để xem sinh viên` : 'Các lớp bạn đang phụ trách'}</p>
          </div>
          <button
            type="button"
            className="teacher-panel-refresh"
            onClick={() => {
              loadTeacherDashboard?.({ forceClasses: true });
              setInsightRefresh((value) => value + 1);
            }}
            disabled={classesLoading || teacherDashboardLoading || !loadTeacherDashboard}
            aria-label="Làm mới lớp được phân công và tín hiệu học tập"
          >
            <RefreshCw size={14} /> Làm mới
          </button>
        </div>
        {classesLoading && !classesList.length ? (
          <div className="teacher-classes-empty">
            <GraduationCap size={22} />
            <strong>Đang tải dữ liệu lớp...</strong>
            <span>Hệ thống đang lấy danh sách lớp được phân công.</span>
          </div>
        ) : classesList.length === 0 ? (
          <div className="teacher-classes-empty">
            <GraduationCap size={22} />
            <strong>Chưa được phân công lớp</strong>
            <span>Tài khoản chưa có lớp học phần. Khi được gán lớp, danh sách sẽ hiện tại đây.</span>
          </div>
        ) : (
          <div className="teacher-classes-list">
            {classesList.map((c, i) => {
              const classValue = getClassOptionValue(c);
              const isCurrentClass = Boolean(findTeacherClass([c], classId));
              const knownCount = Number.isFinite(Number(c.studentCount)) ? Number(c.studentCount) : null;
              const studentCount = isCurrentClass && !studentsLoading
                ? teacherStudents.length
                : knownCount;
              return (
                <button
                  type="button"
                  key={classValue || i}
                  className={`teacher-class-card ${isCurrentClass ? 'is-active' : ''}`}
                  onClick={() => openClassRoster(c)}
                  disabled={!classValue}
                  aria-pressed={isCurrentClass}
                >
                  <span className="teacher-class-card__icon" aria-hidden="true">
                    <GraduationCap size={18} />
                  </span>
                  <span className="teacher-class-card__body">
                    <strong>{c.name}</strong>
                    <span>
                      {c.courseId ? <em>{c.courseId}</em> : null}
                      <em>{studentCount == null ? 'Đang đếm sĩ số' : `${studentCount} sinh viên`}</em>
                    </span>
                  </span>
                  <span className="teacher-class-card__side">
                    <small><Users size={13} /> Xem sinh viên</small>
                  </span>
                </button>
              );
            })}
          </div>
        )}
      </section>

      <TeacherTopicInsights
        key={`${courseId || ''}::${classId || ''}`}
        teacherId={teacherId}
        courseId={courseId}
        classId={classId}
        className={currentClass?.name}
        triggerToast={triggerToast}
        refreshToken={insightRefresh}
      />

      <Drawer
        className="teacher-class-roster"
        title={rosterClass?.name ? `Sinh viên trong ${rosterClass.name}` : 'Danh sách sinh viên'}
        open={rosterOpen}
        onClose={() => setRosterOpen(false)}
        width={720}
        destroyOnHidden
      >
        <div className="teacher-class-roster__meta">
          <span>{rosterClass?.courseId ? `Môn ${rosterClass.courseId}` : 'Môn học'}</span>
          <span>{rosterStudents.length} sinh viên</span>
        </div>
        <DataTable
          columns={studentColumns}
          data={rosterStudents}
          loading={studentsLoading && !rosterStudents.length}
          emptyText="Lớp chưa có sinh viên hoặc chưa tải được danh sách."
          searchKeys={['fullName', 'name', 'email', 'studentEmail', 'studentCode', 'status', 'weakTopics']}
          searchPlaceholder="Tìm sinh viên, email hoặc mã số"
        />
      </Drawer>
    </div>
  );
}

export default TeacherClassesTab;
