import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { BookOpen, CheckCircle2, MessageSquare, Target } from 'lucide-react';
import MetricStrip from '../../components/common/MetricStrip';
import PageHeader from '../../components/common/PageHeader';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import CourseStatisticsPanel from './CourseStatisticsPanel';
import { StatisticsToolbar } from './StatisticsParts';
import { STATISTICS_QUERY_ROOT, exportCourseRows, formatCount, formatRate } from './statisticsFormat';

/** Sum over course rows; a student in two courses is counted in each course. */
function sumRows(rows) {
  const sum = (pick) => rows.reduce((total, row) => total + (Number(pick(row.totals || {})) || 0), 0);
  const answered = sum((totals) => totals.answeredCount);
  const correct = sum((totals) => totals.correctCount);
  return {
    questions: sum((totals) => totals.questionCount),
    sessions: sum((totals) => totals.sessionCount),
    answered,
    correct,
    wrong: sum((totals) => totals.wrongCount),
    rate: answered ? Math.round((correct * 1000) / answered) / 10 : null,
  };
}

/**
 * Teacher (only own classes) and Senior Mentor: statistics per course.
 * Admin uses the same panel inside the admin statistics page.
 */
export default function CourseStatisticsPage({ role }) {
  const queryClient = useQueryClient();
  const [range, setRange] = useState({ from: '', to: '' });
  const listQuery = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'courses', range.from, range.to],
    queryFn: ({ signal }) => learningStatisticsApi.courses(range, { signal }),
  });
  const rows = listQuery.data || [];
  const sums = sumRows(rows);
  const isTeacher = role === 'teacher';

  return (
    <div className="learning-statistics-page">
      <PageHeader
        eyebrow={isTeacher ? 'Giảng dạy' : 'Thống kê'}
        title="Thống kê theo môn"
        description={isTeacher
          ? 'Sinh viên các lớp bạn dạy: ai đã hỏi AI Tutor, trả lời Kiểm tra hiểu đúng hay sai, tỉ lệ đúng và mức hỗ trợ.'
          : 'Mỗi môn: bao nhiêu sinh viên hỏi AI Tutor, trả lời Kiểm tra hiểu đúng hay sai, tỉ lệ đúng và mức hỗ trợ.'}
        actions={(
          <StatisticsToolbar
            range={range}
            onRangeChange={setRange}
            onRefresh={() => queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] })}
            onExport={() => exportCourseRows(rows)}
            exportDisabled={!rows.length}
          />
        )}
      />
      <MetricStrip
        ariaLabel="Tổng các môn"
        items={[
          { key: 'courses', label: 'Số môn', value: formatCount(rows.length), description: `${formatCount(sums.sessions)} lượt học`, icon: BookOpen },
          { key: 'questions', label: 'Số câu hỏi', value: formatCount(sums.questions), description: 'Sinh viên hỏi AI Tutor', icon: MessageSquare },
          {
            key: 'answers', label: 'Trả lời Kiểm tra hiểu', value: formatCount(sums.answered),
            description: `${formatCount(sums.correct)} đúng, ${formatCount(sums.wrong)} sai`, icon: CheckCircle2,
          },
          { key: 'rate', label: 'Tỉ lệ đúng', value: formatRate(sums.rate), description: 'Đúng / đã trả lời', icon: Target },
        ]}
      />
      <div style={{ marginTop: 16 }}>
        <CourseStatisticsPanel range={range} rows={rows} loading={listQuery.isFetching} error={listQuery.error} />
      </div>
    </div>
  );
}
