import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Alert, Empty, Select, Skeleton, Space, Table,
} from 'antd';
import {
  Bar, BarChart, CartesianGrid, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import StatusLabel from '../../components/common/StatusLabel';
import { getUserFacingError } from '../../services/apiClient';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import { STATUS_COLORS, useChartColors } from './chartColors';
import { Figure } from './InsightsOverview';
import { LevelTag } from './StatisticsParts';
import { STATISTICS_QUERY_ROOT, STATISTICS_STALE_MS, formatCount } from './statisticsFormat';
import { formatNumber, formatPercent } from './statisticsMath';
import {
  RANK_LABEL, TREND_TEXT, courseEvents, dateTimeText, dayMonth, levelPoints, questionBars, quizPoints, timeDomain,
  timeTicks,
} from './timelinePoints';
import './InsightsOverview.css';

const KIND_LABELS = {
  SESSION: 'Lượt học',
  QUIZ: 'Quiz luyện tập',
  QUESTIONS: 'Hỏi gia sư AI',
  ESCALATION: 'Nhờ giảng viên',
};

function PointTooltip({ active, payload, valueLabel, format }) {
  if (!active || !payload?.length) return null;
  const point = payload[0].payload;
  return (
    <div className="insight-tooltip">
      <strong>{valueLabel === 'Câu hỏi' ? dayMonth(point.time) : dateTimeText(point.time)}</strong>
      <div>{valueLabel}: {format(payload[0].value)}</div>
    </div>
  );
}

/** One measure of the course over time, on the time axis shared by the three charts. */
function TimeChart({
  kind, points, dataKey, domain, yDomain, ticks, tickFormat, valueLabel, format, ariaLabel, children,
}) {
  const colors = useChartColors();
  const axisTick = { fill: colors.muted, fontSize: 12 };
  const axes = (
    <>
      <CartesianGrid vertical={false} stroke={colors.grid} />
      <XAxis
        dataKey="time"
        type="number"
        domain={domain}
        ticks={timeTicks(domain)}
        interval={0}
        tickFormatter={dayMonth}
        tick={axisTick}
        axisLine={{ stroke: colors.axis }}
        tickLine={false}
      />
      <YAxis
        tick={axisTick}
        axisLine={false}
        tickLine={false}
        width={kind === 'level' ? 78 : 40}
        domain={yDomain}
        ticks={ticks}
        allowDecimals={false}
        tickFormatter={tickFormat}
      />
      <Tooltip content={<PointTooltip valueLabel={valueLabel} format={format} />} cursor={{ stroke: colors.axis }} />
    </>
  );
  return (
    <div className="insight-chart" role="img" aria-label={ariaLabel}>
      <ResponsiveContainer width="100%" height={180}>
        {kind === 'bar' ? (
          <BarChart data={points} margin={{ top: 8, right: 12, bottom: 0, left: 0 }}>
            {axes}
            <Bar dataKey={dataKey} fill={colors.series} radius={[3, 3, 0, 0]} barSize={6} isAnimationActive={false} />
          </BarChart>
        ) : (
          <LineChart data={points} margin={{ top: 8, right: 12, bottom: 0, left: 0 }}>
            {axes}
            {children}
            <Line
              dataKey={dataKey}
              type={kind === 'level' ? 'stepAfter' : 'linear'}
              stroke={colors.series}
              strokeWidth={2}
              dot={{ r: 4, fill: colors.series, stroke: colors.surface, strokeWidth: 2 }}
              activeDot={{ r: 5, stroke: colors.surface, strokeWidth: 2 }}
              isAnimationActive={false}
            />
          </LineChart>
        )}
      </ResponsiveContainer>
    </div>
  );
}

const eventColumns = [
  {
    title: 'Thời gian', key: 'time', width: 150,
    render: (_, row) => (row.dateOnly ? dateTimeText(row.time).slice(6) : dateTimeText(row.time)),
  },
  { title: 'Việc', dataIndex: 'kind', width: 140, render: (value) => KIND_LABELS[value] || value },
  {
    title: 'Chi tiết',
    key: 'detail',
    render: (_, row) => {
      if (row.kind === 'SESSION') return <LevelTag level={row.level === 'UNKNOWN' ? null : row.level} />;
      if (row.kind === 'QUIZ') return row.percent === null || row.percent === undefined ? 'Không có điểm' : formatPercent(row.percent);
      if (row.kind === 'QUESTIONS') return `${formatCount(row.count)} câu trong ngày`;
      return (
        <Space size={6} wrap>
          {row.status && <StatusLabel status={row.status} />}
          {row.teacherName && <span>Giảng viên: {row.teacherName}</span>}
        </Space>
      );
    },
  },
];

function CourseSummary({ course }) {
  return (
    <Space size={[16, 6]} wrap className="insight-note" style={{ margin: '0 0 8px' }}>
      <span>
        Mức: {course.firstLevel ? <LevelTag level={course.firstLevel} /> : '-'}
        {course.latestLevel && course.trend && course.trend !== 'SAME' && <> đến <LevelTag level={course.latestLevel} /></>}
        {' '}
        {course.trend ? `(${TREND_TEXT[course.trend]})` : '(chưa đủ 2 lượt học có mức)'}
      </span>
      <span>Lượt học: {formatCount(course.sessionCount)}</span>
      <span>Câu hỏi: {formatCount(course.questionCount)}</span>
      <span>Quiz: {course.quizCount ? `${formatCount(course.quizCount)} bài, TB ${formatPercent(course.quizAverage)}` : 'chưa làm'}</span>
      <span>Nhờ giảng viên: {formatCount(course.escalationCount)}</span>
    </Space>
  );
}

/**
 * "Diễn biến theo môn": the support level of each session, quiz scores, questions per day and
 * questions sent to a teacher, for one course of the student at a time.
 */
export default function StudentTimeline({ studentId, range }) {
  const [courseId, setCourseId] = useState('');
  const query = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'student-timeline', studentId, range.from, range.to],
    staleTime: STATISTICS_STALE_MS,
    queryFn: ({ signal }) => learningStatisticsApi.studentTimeline(studentId, range, { signal }),
    enabled: Boolean(studentId),
  });
  const courses = query.data?.courses || [];
  const course = courses.find((item) => item.courseId === courseId) || courses[0];
  const domain = timeDomain(course);
  const levels = levelPoints(course);
  const quizzes = quizPoints(course);
  const questions = questionBars(course);
  const unknown = (course?.sessions || []).length - levels.length;

  return (
    <section aria-label="Diễn biến theo môn" style={{ marginTop: 20 }}>
      <Space wrap style={{ width: '100%', justifyContent: 'space-between', marginBottom: 8 }}>
        <strong>Diễn biến theo môn</strong>
        {courses.length > 0 && (
          <Select
            style={{ minWidth: 280 }}
            value={course?.courseId}
            onChange={setCourseId}
            aria-label="Chọn môn để xem diễn biến"
            options={courses.map((item) => ({
              value: item.courseId,
              label: `${item.courseId}${item.courseName ? ` - ${item.courseName}` : ''} (${formatCount(item.sessionCount)} lượt học)`,
            }))}
          />
        )}
      </Space>
      {query.isError && <Alert type="error" showIcon title={getUserFacingError(query.error, 'Không tải được diễn biến của sinh viên.')} />}
      {query.isPending && <Skeleton active paragraph={{ rows: 4 }} />}
      {!query.isPending && !query.isError && !course && (
        <Empty description="Sinh viên chưa có hoạt động nào trong kỳ đang xem." image={Empty.PRESENTED_IMAGE_SIMPLE} />
      )}
      {course && (
        <>
          <CourseSummary course={course} />
          <div className="insight-figures student-timeline__figures">
            <Figure
              number="Hình A"
              title="Mức hỗ trợ của từng lượt học"
              note={`Lên cao là cần ít hỗ trợ hơn.${unknown > 0 ? ` ${unknown} lượt chưa có mức không vẽ.` : ''}`}
            >
              {levels.length ? (
                <TimeChart
                  kind="level"
                  points={levels}
                  dataKey="rank"
                  domain={domain}
                  yDomain={[0.5, 3.5]}
                  ticks={[1, 2, 3]}
                  tickFormat={(value) => RANK_LABEL[value] || ''}
                  valueLabel="Mức"
                  format={(value) => RANK_LABEL[value]}
                  ariaLabel="Biểu đồ mức hỗ trợ của từng lượt học"
                />
              ) : <p className="insight-empty">Chưa có lượt học nào có mức.</p>}
            </Figure>
            <Figure number="Hình B" title="Điểm từng bài quiz (%)" note="Đường ngang là mức 50%.">
              {quizzes.length ? (
                <TimeChart
                  kind="line"
                  points={quizzes}
                  dataKey="percent"
                  domain={domain}
                  yDomain={[0, 100]}
                  ticks={[0, 25, 50, 75, 100]}
                  tickFormat={(value) => formatNumber(value)}
                  valueLabel="Điểm"
                  format={(value) => formatPercent(value)}
                  ariaLabel="Biểu đồ điểm từng bài quiz"
                >
                  <ReferenceLine y={50} stroke={STATUS_COLORS.neutral} strokeDasharray="4 4" />
                </TimeChart>
              ) : <p className="insight-empty">Chưa nộp bài quiz luyện tập nào.</p>}
            </Figure>
            <Figure number="Hình C" title="Số câu hỏi gửi gia sư AI theo ngày">
              {questions.length ? (
                <TimeChart
                  kind="bar"
                  points={questions}
                  dataKey="count"
                  domain={domain}
                  tickFormat={(value) => formatNumber(value)}
                  valueLabel="Câu hỏi"
                  format={(value) => `${formatCount(value)} câu`}
                  ariaLabel="Biểu đồ cột số câu hỏi theo ngày"
                />
              ) : <p className="insight-empty">Chưa hỏi gia sư AI câu nào.</p>}
            </Figure>
          </div>
          <Table
            rowKey="key"
            size="small"
            style={{ marginTop: 12 }}
            columns={eventColumns}
            dataSource={courseEvents(course)}
            pagination={{ pageSize: 8, hideOnSinglePage: true, showSizeChanger: false }}
            locale={{ emptyText: 'Không có hoạt động.' }}
          />
        </>
      )}
    </section>
  );
}
