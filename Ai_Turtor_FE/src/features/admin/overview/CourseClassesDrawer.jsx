import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Alert, Drawer, Input, Space, Table, Tag,
} from 'antd';

import StatusLabel from '../../../components/common/StatusLabel';
import { getUserFacingError } from '../../../services/apiClient';
import { classStudents } from '../../../services/adminManagementApi';
import { formatCount } from '../../learning-statistics/statisticsFormat';
import { matches, TEACHING_PROBLEMS } from '../management/managementFormat';
import { TEACHING_LOAD_KEY } from '../management/managementQueries';

const classKey = (row) => `${row.courseId}/${row.classId}`;

const studentColumns = [
  { title: 'MSSV', dataIndex: 'studentCode', width: 120, render: (value) => value || '-' },
  {
    title: 'Họ tên',
    key: 'name',
    render: (_, row) => (
      <div className="admin-overview__name">
        <strong>{row.studentName || row.studentEmail || row.studentId}</strong>
        {row.studentEmail && <small>{row.studentEmail}</small>}
      </div>
    ),
  },
  { title: 'Trạng thái', dataIndex: 'status', width: 150, render: (value) => <StatusLabel status={value || 'ACTIVE'} /> },
];

/** The students of the chosen class, with a search on code, name and email. */
function ClassStudents({ row }) {
  const [keyword, setKeyword] = useState('');
  const query = useQuery({
    queryKey: [...TEACHING_LOAD_KEY, 'class-students', row.courseId, row.classId],
    queryFn: ({ signal }) => classStudents(row.courseId, row.classId, { signal }),
  });
  if (query.error) {
    return <Alert type="error" showIcon title={getUserFacingError(query.error, 'Không tải được sinh viên của lớp.')} />;
  }
  const all = query.data || [];
  const shown = all.filter((item) => matches(keyword, item.studentCode, item.studentName, item.studentEmail));
  return (
    <Space orientation="vertical" size={8} style={{ width: '100%' }}>
      <div className="admin-overview__tab-bar">
        <strong>
          Sinh viên lớp {row.classId}
          {query.data && ` (${keyword ? `${formatCount(shown.length)} / ` : ''}${formatCount(all.length)})`}
        </strong>
        <Input.Search
          allowClear
          placeholder="Tìm MSSV, họ tên, email"
          aria-label={`Tìm sinh viên lớp ${row.classId}`}
          style={{ maxWidth: 280 }}
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
        />
      </div>
      <Table
        rowKey={(item) => item.id || item.studentId}
        size="small"
        loading={query.isPending}
        dataSource={shown}
        columns={studentColumns}
        pagination={shown.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
        locale={{ emptyText: query.isPending ? 'Đang tải...' : 'Lớp chưa có sinh viên phù hợp.' }}
      />
    </Space>
  );
}

/**
 * One course seen from a teacher: every class of the course (term, teacher, students) on top and the
 * students of the chosen class below. `classes` are the course's classes from the teaching load;
 * `initialClassId` is the class clicked, shown first.
 */
export default function CourseClassesDrawer({
  course, classes, initialClassId, onClose,
}) {
  const [classId, setClassId] = useState(initialClassId);
  if (!course) return null;
  const selected = classes.find((row) => row.classId === classId) || classes[0];
  const students = classes.reduce((sum, row) => sum + Number(row.studentCount || 0), 0);

  return (
    <Drawer
      open
      size={820}
      onClose={onClose}
      title={(
        <Space wrap size={8}>
          <span>{course.courseId}</span>
          {course.courseName && <span className="admin-muted">{course.courseName}</span>}
        </Space>
      )}
    >
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <div>
          <strong>
            {`Lớp của môn ${course.courseId} (${formatCount(classes.length)} lớp, ${formatCount(students)} sinh viên)`}
          </strong>
          <Table
            rowKey={classKey}
            size="small"
            dataSource={classes}
            pagination={classes.length > 8 ? { pageSize: 8, showSizeChanger: false } : false}
            rowClassName={(row) => `admin-overview__row${selected && classKey(row) === classKey(selected) ? ' admin-overview__row--selected' : ''}`}
            onRow={(row) => ({
              onClick: () => setClassId(row.classId),
              onKeyDown: (event) => { if (event.key === 'Enter') setClassId(row.classId); },
              tabIndex: 0,
              'aria-label': `Xem sinh viên lớp ${row.classId}`,
            })}
            columns={[
              {
                title: 'Lớp',
                dataIndex: 'classId',
                width: 150,
                render: (value) => <strong>{value}</strong>,
              },
              { title: 'Học kỳ', dataIndex: 'semesterId', width: 100, render: (value) => value || '-' },
              {
                title: 'Giảng viên',
                key: 'teacher',
                render: (_, row) => (row.problem
                  ? <Tag color="warning">{TEACHING_PROBLEMS[row.problem] || row.problem}</Tag>
                  : row.teacherName || '-'),
              },
              { title: 'Trạng thái', dataIndex: 'status', width: 150, render: (value) => <StatusLabel status={value || 'ACTIVE'} /> },
              { title: 'Số SV', dataIndex: 'studentCount', width: 80, align: 'right', render: formatCount },
            ]}
          />
          <p className="admin-overview__hint" style={{ marginTop: 6 }}>Bấm vào một lớp để xem sinh viên của lớp đó.</p>
        </div>
        {selected && <ClassStudents key={classKey(selected)} row={selected} />}
      </Space>
    </Drawer>
  );
}
