import { useQuery } from '@tanstack/react-query';
import {
  Alert, Button, Space, Table, Tooltip,
} from 'antd';
import { Download, Users } from 'lucide-react';
import StatusLabel from '../../components/common/StatusLabel';
import { getUserFacingError } from '../../services/apiClient';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import { NO_CLASS_LABEL, classCsvColumns, classIndicators } from './classComparison';
import {
  STATISTICS_QUERY_ROOT, STATISTICS_STALE_MS, byNumber, byText, downloadCsv, formatCount,
} from './statisticsFormat';
import { formatNumber, formatPercent } from './statisticsMath';

/** "n (x%)", or "-" when there is nothing to divide by. */
const share = (count, rate, total) => (total ? `${formatCount(count)}/${formatCount(total)} (${formatPercent(rate)})` : '-');

/**
 * "So sánh các lớp": the classes of one course side by side. A row (or its button) shows the
 * students of that class in the table below.
 */
export default function ClassComparisonTable({ courseId, range, onSelectClass }) {
  const query = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'course-classes', courseId, range.from, range.to],
    staleTime: STATISTICS_STALE_MS,
    queryFn: ({ signal }) => learningStatisticsApi.courseClasses(courseId, range, { signal }),
    enabled: Boolean(courseId),
  });
  const rows = query.data?.classes || [];

  const columns = [
    {
      title: 'Lớp',
      key: 'class',
      fixed: 'left',
      width: 150,
      sorter: byText((row) => row.classId || '~'),
      render: (_, row) => (
        <div className="entity-name-cell">
          <strong>{row.classId || NO_CLASS_LABEL}</strong>
          {row.classId
            ? <span>{row.semesterId ? `Kỳ ${row.semesterId}` : 'Không có kỳ'} {row.status && <StatusLabel status={row.status} />}</span>
            : <span>Học môn nhưng không thuộc lớp nào</span>}
        </div>
      ),
    },
    { title: 'Giảng viên', dataIndex: 'teacherName', width: 160, sorter: byText((row) => row.teacherName), render: (value) => value || '-' },
    {
      title: 'Số SV', key: 'students', align: 'right', width: 80,
      sorter: byNumber((row) => row.totals?.studentCount), render: (_, row) => formatCount(row.totals?.studentCount),
    },
    {
      title: <Tooltip title="SV đã hỏi gia sư AI ít nhất 1 lần / số SV của lớp">Đã dùng gia sư AI</Tooltip>,
      key: 'adoption', align: 'right', width: 150,
      sorter: byNumber((row) => classIndicators(row).adoption),
      render: (_, row) => share(row.totals?.askedStudentCount, classIndicators(row).adoption, row.totals?.studentCount),
    },
    {
      title: <Tooltip title="Tổng câu hỏi; trong ngoặc là trung bình trên một SV đã dùng gia sư AI">Câu hỏi</Tooltip>,
      key: 'questions', align: 'right', width: 110,
      sorter: byNumber((row) => row.totals?.questionCount),
      render: (_, row) => (row.totals?.askedStudentCount
        ? `${formatCount(row.totals.questionCount)} (${formatNumber(classIndicators(row).questionsPerActive)})`
        : formatCount(row.totals?.questionCount)),
    },
    {
      title: 'Nhờ GV', key: 'escalations', align: 'right', width: 80,
      sorter: byNumber((row) => row.totals?.escalationCount), render: (_, row) => formatCount(row.totals?.escalationCount),
    },
    {
      title: <Tooltip title="SV có lượt học gần nhất ở mức Hỗ trợ cao / SV đã có mức">Hỗ trợ cao</Tooltip>,
      key: 'high', align: 'right', width: 130,
      sorter: byNumber((row) => classIndicators(row).highSupportShare),
      render: (_, row) => share(classIndicators(row).highSupport, classIndicators(row).highSupportShare, classIndicators(row).knownLevels),
    },
    {
      title: <Tooltip title="SV chuyển sang mức cần ít hỗ trợ hơn giữa lượt học đầu và gần nhất / SV có từ 2 lượt học có mức">Cần ít hỗ trợ hơn</Tooltip>,
      key: 'improved', align: 'right', width: 140,
      sorter: byNumber((row) => classIndicators(row).improved),
      render: (_, row) => share(row.improved, classIndicators(row).improved, row.progressPairs),
    },
    {
      title: <Tooltip title="SV chuyển sang mức cần nhiều hỗ trợ hơn / SV có từ 2 lượt học có mức">Cần hỗ trợ nhiều hơn</Tooltip>,
      key: 'declined', align: 'right', width: 150,
      sorter: byNumber((row) => classIndicators(row).declined),
      render: (_, row) => share(row.declined, classIndicators(row).declined, row.progressPairs),
    },
    {
      title: <Tooltip title="Điểm trung bình các bài quiz luyện tập đã nộp; trong ngoặc là số bài">Quiz TB</Tooltip>,
      key: 'quiz', align: 'right', width: 110,
      sorter: byNumber((row) => row.quizAverage),
      render: (_, row) => (row.quizAttemptCount ? `${formatPercent(row.quizAverage)} (${formatCount(row.quizAttemptCount)})` : '-'),
    },
    {
      title: '',
      key: 'actions',
      width: 56,
      fixed: 'right',
      render: (_, row) => (row.classId ? (
        <Tooltip title="Xem sinh viên của lớp">
          <Button
            size="small"
            aria-label={`Xem sinh viên lớp ${row.classId}`}
            icon={<Users size={14} />}
            onClick={() => onSelectClass(row.classId)}
          />
        </Tooltip>
      ) : null),
    },
  ];

  return (
    <section aria-label="So sánh các lớp" style={{ marginBottom: 16 }}>
      <Space wrap style={{ width: '100%', justifyContent: 'space-between', marginBottom: 8 }}>
        <strong>So sánh các lớp ({formatCount(rows.length)})</strong>
        <Button
          size="small"
          icon={<Download size={14} />}
          disabled={!rows.length}
          onClick={() => downloadCsv(`so-sanh-lop-${courseId}.csv`, classCsvColumns, rows)}
        >
          Xuất CSV lớp
        </Button>
      </Space>
      {query.isError && (
        <Alert type="error" showIcon title={getUserFacingError(query.error, 'Không tải được bảng so sánh lớp.')} />
      )}
      <Table
        rowKey={(row) => row.classId || '__none__'}
        size="small"
        loading={query.isFetching}
        columns={columns}
        dataSource={rows}
        pagination={rows.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
        scroll={{ x: 1300 }}
        locale={{ emptyText: query.isPending ? 'Đang tải...' : 'Môn này chưa có lớp nào.' }}
        onRow={(row) => ({ onDoubleClick: () => row.classId && onSelectClass(row.classId) })}
      />
    </section>
  );
}
