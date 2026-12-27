import { useQuery } from '@tanstack/react-query';
import { Table } from 'antd';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import { STATISTICS_STALE_MS, byNumber, byText, formatCount, statisticsKey } from './statisticsFormat';

const ALL_TIME = { from: '', to: '' };

const columns = [
  { title: 'Lớp', key: 'class', render: (_, row) => <strong>{row.courseId}/{row.classId}</strong>, sorter: byText((row) => `${row.courseId}/${row.classId}`) },
  { title: 'Tên môn', dataIndex: 'courseName', render: (value) => value || '-' },
  { title: 'Kỳ', dataIndex: 'semesterId', width: 100, render: (value) => value || '-' },
  { title: 'Giảng viên', dataIndex: 'teacherName', sorter: byText((row) => row.teacherName), render: (value) => value || 'Chưa có giảng viên' },
  { title: 'Số SV', dataIndex: 'studentCount', align: 'right', width: 100, sorter: byNumber((row) => row.studentCount), render: formatCount },
];

/** Active classes with students where nobody has asked the AI tutor yet; nothing is shown when there is none. */
export default function UnusedClassesTable() {
  const { data: rows = [] } = useQuery({
    queryKey: statisticsKey('unused-classes', ALL_TIME),
    staleTime: STATISTICS_STALE_MS,
    queryFn: ({ signal }) => learningStatisticsApi.unusedClasses(ALL_TIME, { signal }),
  });
  if (!rows.length) return null;
  return (
    <section aria-labelledby="unused-classes-title" style={{ marginTop: 24 }}>
      <h3 id="unused-classes-title" style={{ margin: 0 }}>Lớp chưa có sinh viên nào hỏi gia sư AI ({formatCount(rows.length)})</h3>
      <p className="insight-note" style={{ margin: '4px 0 12px' }}>
        Lớp đang mở, đã có sinh viên. Tính từ trước đến nay, không theo bộ lọc ngày.
      </p>
      <Table
        rowKey={(row) => `${row.courseId}/${row.classId}`}
        size="small"
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 10, hideOnSinglePage: true, showSizeChanger: false }}
        scroll={{ x: 700 }}
      />
    </section>
  );
}
