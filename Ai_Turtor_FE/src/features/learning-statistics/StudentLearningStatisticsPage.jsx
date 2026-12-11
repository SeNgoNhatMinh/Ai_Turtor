import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert } from 'antd';
import { BookOpen, CheckCircle2, MessageSquare, Target } from 'lucide-react';
import MetricStrip from '../../components/common/MetricStrip';
import PageHeader from '../../components/common/PageHeader';
import { getUserFacingError } from '../../services/apiClient';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import { LevelTag, StatisticsToolbar } from './StatisticsParts';
import StudentCoursesTable from './StudentCoursesTable';
import {
  STATISTICS_QUERY_ROOT, downloadCsv, formatCount, formatDateTime, formatRate, levelLabel,
} from './statisticsFormat';

/** Student page: my questions, my answers to "Kiểm tra hiểu", my correct rate and level per course. */
export default function StudentLearningStatisticsPage() {
  const queryClient = useQueryClient();
  const [range, setRange] = useState({ from: '', to: '' });
  const meQuery = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'me', range.from, range.to],
    queryFn: ({ signal }) => learningStatisticsApi.me(range, { signal }),
  });
  const student = meQuery.data?.student;
  const courses = meQuery.data?.courses || [];

  const exportCsv = () => downloadCsv('thong-ke-hoc-tap-cua-toi.csv', [
    { title: 'Mã môn', value: (row) => row.courseId },
    { title: 'Tên môn', value: (row) => row.courseName },
    { title: 'Lớp', value: (row) => row.classId },
    { title: 'Câu hỏi', value: (row) => row.questionCount },
    { title: 'Đã trả lời', value: (row) => row.answeredCount },
    { title: 'Đúng', value: (row) => row.correctCount },
    { title: 'Sai', value: (row) => row.wrongCount },
    { title: 'Tỉ lệ đúng (%)', value: (row) => row.correctRate ?? '' },
    { title: 'Lượt học', value: (row) => row.sessionCount },
    { title: 'Mức hiện tại', value: (row) => levelLabel(row.supportLevel) },
    { title: 'Hoạt động gần nhất', value: (row) => formatDateTime(row.lastActivityAt) },
  ], courses);

  return (
    <div className="learning-statistics-page">
      <PageHeader
        eyebrow="Học tập"
        title="Thống kê học tập của tôi"
        description="Số câu đã hỏi AI Tutor, số câu Kiểm tra hiểu trả lời đúng hay sai và tỉ lệ đúng theo từng môn."
        actions={(
          <StatisticsToolbar
            range={range}
            onRangeChange={setRange}
            onRefresh={() => queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT, 'me'] })}
            onExport={exportCsv}
            exportDisabled={!courses.length}
          />
        )}
      />
      {meQuery.isError && (
        <Alert type="error" showIcon style={{ marginBottom: 16 }} title={getUserFacingError(meQuery.error, 'Không tải được thống kê.')} />
      )}
      {student && (
        <MetricStrip
          ariaLabel="Chỉ số học tập của tôi"
          items={[
            {
              key: 'courses', label: 'Môn học', value: formatCount(student.courseCount),
              description: `${formatCount(student.sessionCount)} lượt học`, icon: BookOpen,
            },
            {
              key: 'questions', label: 'Câu đã hỏi', value: formatCount(student.questionCount),
              description: `${formatCount(student.escalationCount)} lần nhờ giảng viên`, icon: MessageSquare,
            },
            {
              key: 'answers', label: 'Trả lời Kiểm tra hiểu', value: formatCount(student.answeredCount),
              description: `${formatCount(student.correctCount)} đúng, ${formatCount(student.wrongCount)} sai`, icon: CheckCircle2,
            },
            {
              key: 'rate', label: 'Tỉ lệ đúng', value: formatRate(student.correctRate),
              description: <>Mức gần nhất: <LevelTag level={student.supportLevel} /></>, icon: Target,
            },
          ]}
        />
      )}
      <div style={{ marginTop: 16 }}>
        <StudentCoursesTable rows={courses} loading={meQuery.isFetching} />
      </div>
    </div>
  );
}
