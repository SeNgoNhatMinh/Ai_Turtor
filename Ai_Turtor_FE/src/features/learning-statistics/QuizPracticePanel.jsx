import { Alert, Skeleton, Table } from 'antd';
import { useChartColors } from './chartColors';
import { LabelledBars, TrendChart } from './InsightCharts';
import { Figure, Section, Stat } from './InsightsOverview';
import { byNumber, byText, formatCount } from './statisticsFormat';
import {
  formatInterval, formatNumber, formatPercent, medianIqr, percent, wilson,
} from './statisticsMath';
import { LOW_QUIZ_PERCENT as LOW, weeklyPoints } from './practiceStatistics';
import './InsightsOverview.css';

const courseColumns = [
  {
    title: 'Môn học',
    key: 'course',
    sorter: byText((row) => row.courseId),
    render: (_, row) => (
      <div className="entity-name-cell">
        <strong>{row.courseId}</strong>
        {row.courseName && <span>{row.courseName}</span>}
      </div>
    ),
  },
  { title: 'SV đã làm', dataIndex: 'studentCount', align: 'right', width: 100, sorter: byNumber((row) => row.studentCount), render: formatCount },
  { title: 'Bài đã nộp', dataIndex: 'attemptCount', align: 'right', width: 110, sorter: byNumber((row) => row.attemptCount), render: formatCount, defaultSortOrder: 'descend' },
  { title: 'Bỏ dở', dataIndex: 'unfinishedCount', align: 'right', width: 90, sorter: byNumber((row) => row.unfinishedCount), render: formatCount },
  {
    title: 'Điểm trung bình',
    dataIndex: 'averagePercent',
    align: 'right',
    width: 140,
    sorter: byNumber((row) => row.averagePercent),
    render: (value) => formatPercent(value),
  },
  {
    title: `Bài dưới ${LOW}%`,
    key: 'low',
    align: 'right',
    width: 140,
    sorter: byNumber((row) => percent(row.lowCount, row.attemptCount)),
    render: (_, row) => (row.attemptCount
      ? `${formatCount(row.lowCount)} (${formatPercent(percent(row.lowCount, row.attemptCount))})`
      : '-'),
  },
];

/** "Quiz luyện tập": do students practise with quizzes, and how well. */
export default function QuizPracticePanel({ query }) {
  const colors = useChartColors();
  if (query.isPending) return <Skeleton active paragraph={{ rows: 8 }} />;
  if (!query.data) {
    return <Alert type="error" showIcon title="Không tải được số liệu quiz. Bấm Làm mới để thử lại." />;
  }
  const data = query.data;
  const practised = wilson(data.studentCount, data.scopeStudentCount);
  const low = wilson(data.scoreBands?.LOW || 0, data.attemptCount);
  const points = weeklyPoints(data.weekly);
  const bands = [
    { key: 'LOW', label: `Dưới ${LOW}%` },
    { key: 'MEDIUM', label: `${LOW}% - 79%` },
    { key: 'HIGH', label: 'Từ 80%' },
  ].map((band, index) => ({ ...band, value: data.scoreBands?.[band.key] || 0, color: colors.ramp[index] }));

  return (
    <div className="insights">
      <Section index={1} title="Quiz luyện tập" question="Sinh viên có tự luyện bằng quiz không, và làm có tốt không?">
        <div className="insight-stats">
          <Stat
            label="Bài quiz đã nộp"
            value={formatNumber(data.attemptCount)}
            detail={`${formatNumber(data.unfinishedCount)} bài tạo rồi bỏ dở`}
            hint="Quiz luyện tập sinh viên đã nộp trong kỳ (theo giờ nộp). Bỏ dở = tạo trong kỳ nhưng chưa nộp."
          />
          <Stat
            label="Tỉ lệ SV đã làm quiz"
            value={formatPercent(practised.rate)}
            detail={`n = ${formatNumber(practised.k)}/${formatNumber(practised.n)} · ${formatInterval(practised)}`}
            n={practised.n}
            hint="Số SV đã nộp ít nhất 1 quiz / số SV đang học (có ghi danh môn hoặc đã làm quiz)."
          />
          <Stat
            label="Điểm trung bình"
            value={data.scores?.n ? `${formatNumber(data.scores.mean)}%` : '-'}
            detail={data.scores?.n ? `Trung vị ${medianIqr(data.scores)}% · n = ${formatNumber(data.scores.n)} bài` : 'Chưa có bài nộp'}
            hint="Điểm của một bài = số câu đúng / số câu. Trung vị [Q1-Q3] tính trên các bài đã nộp."
          />
          <Stat
            label={`Bài dưới ${LOW}%`}
            value={formatPercent(low.rate)}
            detail={`n = ${formatNumber(low.k)}/${formatNumber(low.n)} bài`}
            hint={`Số bài có điểm dưới ${LOW}% / số bài đã nộp. Tỉ lệ cao cho thấy sinh viên còn hổng kiến thức ở môn đó.`}
          />
        </div>
        <div className="insight-figures">
          <Figure number="Hình 1" title="Số bài quiz nộp theo tuần" note="Tuần bắt đầu thứ Hai.">
            <TrendChart
              points={points}
              dataKey="attempts"
              grain="week"
              valueLabel="Bài đã nộp"
              ariaLabel="Biểu đồ cột số bài quiz nộp theo tuần"
            />
          </Figure>
          <Figure number="Hình 2" title="Điểm quiz trung bình theo tuần (%)" note="Tuần không có bài để trống.">
            <TrendChart
              points={points}
              dataKey="average"
              kind="line"
              dots
              grain="week"
              yDomain={[0, 100]}
              valueLabel="Điểm trung bình"
              format={(value) => (value === null || value === undefined ? '-' : `${formatNumber(value)}%`)}
              ariaLabel="Biểu đồ đường điểm quiz trung bình theo tuần"
            />
          </Figure>
          <Figure number="Hình 3" title="Phân bố điểm các bài đã nộp">
            <LabelledBars
              ariaLabel="Số bài quiz theo mức điểm"
              items={bands}
              emptyText="Chưa có bài quiz nào được nộp trong kỳ."
            />
          </Figure>
        </div>
      </Section>
      <Section index={2} title="Quiz theo môn" question="Môn nào sinh viên luyện nhiều, môn nào làm còn kém?">
        <Table
          rowKey="courseId"
          size="small"
          loading={query.isFetching}
          columns={courseColumns}
          dataSource={data.courses || []}
          pagination={(data.courses || []).length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
          locale={{ emptyText: 'Chưa có môn nào có quiz trong kỳ.' }}
          scroll={{ x: 800 }}
        />
      </Section>
    </div>
  );
}
