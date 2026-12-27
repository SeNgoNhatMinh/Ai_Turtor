import { createContext, useContext } from 'react';
import { Alert, Collapse, Skeleton, Tooltip } from 'antd';
import {
  AlertTriangle, ArrowDown, ArrowUp, Info, Minus,
} from 'lucide-react';
import { STATUS_COLORS, useChartColors } from './chartColors';
import { LabelledBars, TrendChart } from './InsightCharts';
import { formatMetric, metricChange, overviewMetrics } from './periodCompare';
import { LEVELS, formatDateTime } from './statisticsFormat';
import {
  SMALL_SAMPLE, formatInterval, formatNumber, formatPercent, formatShare, longDate, meanSd, medianIqr, minMax, percent,
  timeSeries, wilson,
} from './statisticsMath';
import './InsightsOverview.css';

/** Request outcomes in the order of the admin AI trace page; the first three count as answered. */
const AI_STATUSES = [
  { key: 'SUCCESS', label: 'Thành công', color: STATUS_COLORS.good, answered: true },
  { key: 'PARTIAL', label: 'Timeout một phần', color: STATUS_COLORS.warning, answered: true },
  { key: 'SKIPPED', label: 'Bỏ qua', color: STATUS_COLORS.neutral, answered: true },
  { key: 'INCOMPLETE', label: 'Không hoàn tất', color: STATUS_COLORS.serious, answered: false },
  { key: 'TIMED_OUT', label: 'Timeout', color: STATUS_COLORS.serious, answered: false },
  { key: 'FAILED', label: 'Lỗi', color: STATUS_COLORS.critical, answered: false },
];
const KNOWN_LEVELS = LEVELS.filter((level) => level.key !== 'UNKNOWN');

function SmallSample({ n }) {
  if (!n || n >= SMALL_SAMPLE) return null;
  return (
    <Tooltip title={`Mới có ${n} trường hợp (dưới ${SMALL_SAMPLE}), con số có thể thay đổi nhiều. Chưa nên kết luận.`}>
      <span className="insight-small-n"><AlertTriangle size={12} aria-hidden="true" /> ít dữ liệu</span>
    </Tooltip>
  );
}

/** Overview numbers of this period and of the period before, for "so với kỳ trước" (null: no comparison). */
const CompareContext = createContext(null);
const CHANGE_ICONS = { up: ArrowUp, down: ArrowDown, same: Minus };
const CHANGE_TONES = { good: STATUS_COLORS.good, bad: STATUS_COLORS.critical, neutral: STATUS_COLORS.neutral, low: STATUS_COLORS.warning };
const CHANGE_WORDS = { good: 'tốt hơn', bad: 'kém hơn', neutral: '', low: 'có tăng, vẫn còn thấp' };

/** Change against the previous period, with an arrow; the colour only repeats what the words say. */
function StatChange({ metric }) {
  const compare = useContext(CompareContext);
  if (!compare || !metric) return null;
  const change = metricChange(metric, compare.current[metric], compare.previous[metric]);
  const Icon = CHANGE_ICONS[change.direction];
  const word = change.direction && change.direction !== 'same' ? CHANGE_WORDS[change.tone] : '';
  return (
    <Tooltip title={`Kỳ trước (${compare.period}): ${formatMetric(metric, compare.previous[metric])}`}>
      <div className="insight-change" data-tone={change.tone}>
        {Icon && <Icon size={13} color={CHANGE_TONES[change.tone]} aria-hidden="true" />}
        <span>{change.text}{word ? ` · ${word}` : ''}{change.direction ? ' so với kỳ trước' : ''}</span>
      </div>
    </Tooltip>
  );
}

/**
 * A headline number: label, value, the counts under it, an optional note and its change.
 * interval: a Wilson result; its confidence interval is only in the note, for readers who need it.
 */
export function Stat({ label, value, detail, n, hint: note, metric, interval }) {
  const hint = [note, interval?.n ? `${formatInterval(interval)}.` : ''].filter(Boolean).join(' ');
  return (
    <div className="insight-stat">
      <div className="insight-stat__label">
        {label}
        {hint && (
          <Tooltip title={hint}>
            <Info size={13} aria-label={`Cách tính: ${label}`} className="insight-stat__hint" />
          </Tooltip>
        )}
      </div>
      <div className="insight-stat__value">{value}</div>
      <div className="insight-stat__detail">{detail} <SmallSample n={n} /></div>
      <StatChange metric={metric} />
    </div>
  );
}

export function Figure({ number, title, note, children, wide }) {
  return (
    <figure className={`insight-figure${wide ? ' insight-figure--wide' : ''}`}>
      <figcaption>
        <strong>{number}.</strong> {title}
        {note && <small>{note}</small>}
      </figcaption>
      {children}
    </figure>
  );
}

export function Section({ index, title, question, children }) {
  return (
    <section className="insight-section" aria-labelledby={`insight-section-${index}`}>
      <header>
        <h3 id={`insight-section-${index}`}>{index}. {title}</h3>
        <p>{question}</p>
      </header>
      {children}
    </section>
  );
}

const rateValue = (result) => formatPercent(result.rate);

// ------------------------------------------------------------------ Sections

function UsageSection({ insights, series }) {
  const { population, engagement } = insights;
  const adoption = wilson(population.activeStudentCount, population.studentCount);
  const returning = wilson(population.returningStudentCount, population.activeStudentCount);
  const unit = series.grain === 'week' ? 'tuần' : 'ngày';
  return (
    <Section index={1} title="Mức độ sử dụng gia sư AI" question="Sinh viên có dùng hệ thống để học không?">
      <div className="insight-stats">
        <Stat
          label="Sinh viên trong phạm vi"
          metric="students"
          value={formatNumber(population.studentCount)}
          detail={`${formatNumber(population.enrolledCount)} SV có ghi danh môn học`}
          hint="Tài khoản sinh viên đang hoạt động có ghi danh, hoặc có hoạt động học trong kỳ thống kê."
        />
        <Stat
          label="Tỉ lệ SV đã dùng gia sư AI"
          metric="adoption"
          value={rateValue(adoption)}
          detail={formatShare(adoption, 'sinh viên')}
          interval={adoption}
          n={adoption.n}
          hint="Số SV đã gửi ít nhất 1 câu hỏi cho gia sư AI / số SV trong phạm vi."
        />
        <Stat
          label="Tỉ lệ quay lại học"
          metric="returning"
          value={rateValue(returning)}
          detail={formatShare(returning, 'sinh viên')}
          interval={returning}
          n={returning.n}
          hint="SV hỏi gia sư AI vào từ 2 ngày khác nhau trở lên / SV đã dùng gia sư AI."
        />
        <Stat
          label="Câu hỏi của sinh viên"
          metric="questions"
          value={formatNumber(population.questionCount)}
          detail={engagement.questionsPerStudent?.n ? `Mỗi SV thường hỏi khoảng ${formatNumber(engagement.questionsPerStudent.median)} câu` : 'Chưa có dữ liệu'}
          hint="Tổng câu hỏi SV gửi cho gia sư AI. Số câu thường hỏi là trung vị, tính trên SV đã dùng gia sư AI."
        />
      </div>
      <div className="insight-figures">
        <Figure number="Hình 1" title={`Số câu hỏi của sinh viên theo ${unit}`}>
          <TrendChart
            points={series.points}
            dataKey="questions"
            grain={series.grain}
            valueLabel="Câu hỏi"
            ariaLabel={`Biểu đồ cột số câu hỏi theo ${unit}`}
          />
        </Figure>
        <Figure number="Hình 2" title={`Số sinh viên hoạt động theo ${unit}`} note="Mỗi SV tính một lần trong mỗi khoảng.">
          <TrendChart
            points={series.points}
            dataKey="activeStudents"
            kind="line"
            grain={series.grain}
            valueLabel="Sinh viên hỏi gia sư AI"
            ariaLabel={`Biểu đồ đường số sinh viên hoạt động theo ${unit}`}
          />
        </Figure>
      </div>
    </Section>
  );
}

function QualitySection({ insights, series }) {
  const { ai, escalations, ratings, population } = insights;
  const answered = wilson(ai.answeredCount, ai.requestCount);
  const helpful = wilson(ratings.helpfulYes, ratings.helpfulAnswered);
  const accurate = wilson(ratings.accurateYes, ratings.accurateAnswered);
  const perHundred = population.questionCount ? (escalations.total / population.questionCount) * 100 : null;
  const unit = series.grain === 'week' ? 'tuần' : 'ngày';
  const seconds = ai.responseSeconds;
  return (
    <Section index={2} title="Chất lượng phản hồi của AI" question="Gia sư AI có trả lời sinh viên tốt không?">
      <div className="insight-stats">
        <Stat
          label="AI phản hồi xong"
          metric="answered"
          value={rateValue(answered)}
          detail={formatShare(answered, 'yêu cầu')}
          interval={answered}
          n={answered.n}
          hint="Yêu cầu có kết quả Thành công, Timeout một phần hoặc Bỏ qua / tổng yêu cầu đã kết thúc (cùng quy tắc với trang Theo dõi AI). Chỉ cho biết AI có phản hồi, không cho biết câu trả lời đúng hay sai."
        />
        <Stat
          label="Thời gian phản hồi thường gặp"
          metric="seconds"
          value={seconds.n ? `${formatNumber(seconds.median)} giây` : '-'}
          detail={seconds.n ? `90% yêu cầu xong trong ${formatNumber(seconds.p90)} giây` : 'Chưa có dữ liệu'}
          n={seconds.n}
          hint="Từ sự kiện đầu đến sự kiện cuối của mỗi yêu cầu AI đã phản hồi xong. Số lớn là trung vị: một nửa số yêu cầu nhanh hơn mốc này."
        />
        <Stat
          label="Câu hỏi chuyển giảng viên"
          metric="escalationsPer100"
          value={perHundred === null ? '-' : `${formatNumber(perHundred)} / 100 câu`}
          detail={`${formatNumber(escalations.total)} yêu cầu · ${formatNumber(escalations.resolved)} đã xử lý`}
          hint="Số câu SV nhờ giảng viên trên 100 câu hỏi gửi gia sư AI. Càng thấp thì AI tự giải đáp được càng nhiều."
        />
        <Stat
          label="Đánh giá của sinh viên"
          metric="stars"
          value={ratings.stars.n ? `${formatNumber(ratings.stars.mean)} / 5` : '-'}
          detail={ratings.stars.n ? `Trung bình của ${formatNumber(ratings.stars.n)} lượt chấm sao` : 'Chưa có đánh giá sao'}
          n={ratings.stars.n}
          hint="Điểm 1-5 sao SV chấm cho câu trả lời của AI."
        />
      </div>
      <div className="insight-figures">
        <Figure number="Hình 3" title="Kết quả xử lý yêu cầu gửi gia sư AI" note="3 dòng đầu được tính là AI phản hồi xong.">
          <LabelledBars
            ariaLabel="Số yêu cầu theo kết quả xử lý"
            total={ai.requestCount}
            items={AI_STATUSES.map((status) => ({ ...status, value: ai.byStatus?.[status.key] || 0 }))}
          />
        </Figure>
        <Figure number="Hình 4" title={`Tỉ lệ yêu cầu AI phản hồi xong theo ${unit} (%)`} note="Khoảng không có yêu cầu để trống.">
          <TrendChart
            points={series.points}
            dataKey="answeredRate"
            kind="line"
            grain={series.grain}
            yDomain={[0, 100]}
            valueLabel="Phản hồi xong"
            format={(value, point) => `${formatPercent(value)} (${formatNumber(point.aiAnswered)}/${formatNumber(point.aiRequests)} yêu cầu)`}
            ariaLabel={`Biểu đồ đường tỉ lệ yêu cầu AI phản hồi xong theo ${unit}`}
          />
        </Figure>
        <Figure number="Hình 5" title="Phân bố điểm đánh giá của sinh viên">
          <LabelledBars
            ariaLabel="Số đánh giá theo số sao"
            items={[5, 4, 3, 2, 1].map((star) => ({
              key: String(star), label: `${star} sao`, value: ratings.byStars?.[star] || 0,
            }))}
            emptyText="Chưa có sinh viên nào chấm sao cho câu trả lời của AI."
          />
          {(helpful.n > 0 || accurate.n > 0) && (
            <p className="insight-note">
              Thấy hữu ích: {formatPercent(helpful.rate)} ({helpful.n} SV trả lời) · Cho là chính xác: {formatPercent(accurate.rate)} ({accurate.n} SV trả lời)
            </p>
          )}
        </Figure>
        <Figure number="Hình 6" title="Trạng thái câu hỏi chuyển giảng viên">
          <LabelledBars
            ariaLabel="Số câu hỏi chuyển giảng viên theo trạng thái"
            items={[
              { key: 'resolved', label: 'Đã xử lý', value: escalations.resolved, color: STATUS_COLORS.good },
              { key: 'chat', label: 'Đang trao đổi', value: escalations.inChat, color: STATUS_COLORS.warning },
              { key: 'waiting', label: 'Chưa chọn giảng viên', value: escalations.waiting, color: STATUS_COLORS.serious },
              { key: 'cancelled', label: 'Đã hủy', value: escalations.cancelled, color: STATUS_COLORS.neutral },
            ]}
            emptyText="Chưa có câu hỏi nào chuyển giảng viên."
          />
        </Figure>
      </div>
    </Section>
  );
}

function TransitionMatrix({ transitions, colors }) {
  const rows = KNOWN_LEVELS.map((from) => {
    const cells = KNOWN_LEVELS.map((to) => transitions?.[from.key]?.[to.key] || 0);
    return { from, cells, total: cells.reduce((sum, value) => sum + value, 0) };
  });
  const max = Math.max(1, ...rows.flatMap((row) => row.cells));
  return (
    <table className="insight-table insight-matrix">
      <caption>
        <strong>Bảng 1.</strong> Ma trận chuyển mức hỗ trợ (dòng: lượt học đầu, cột: lượt học gần nhất). Ô: n (% theo dòng).
      </caption>
      <thead>
        <tr>
          <th scope="col">Lượt đầu \ Lượt gần nhất</th>
          {KNOWN_LEVELS.map((level) => <th key={level.key} scope="col">{level.label}</th>)}
          <th scope="col">Tổng</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((row) => (
          <tr key={row.from.key}>
            <th scope="row">{row.from.label}</th>
            {row.cells.map((value, index) => {
              const share = percent(value, row.total);
              const strength = value / max;
              return (
                <td
                  key={KNOWN_LEVELS[index].key}
                  className={index === KNOWN_LEVELS.indexOf(row.from) ? 'insight-matrix__same' : undefined}
                  style={{ background: value ? `color-mix(in srgb, ${colors.series} ${Math.round(8 + strength * 30)}%, transparent)` : undefined }}
                >
                  {formatNumber(value)} <small>({share === null ? '-' : `${formatNumber(share)}%`})</small>
                </td>
              );
            })}
            <td>{formatNumber(row.total)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function LearningSection({ insights }) {
  const colors = useChartColors();
  const { progress, engagement, ai, ratings } = insights;
  const improved = wilson(progress.improved, progress.pairCount);
  const same = wilson(progress.same, progress.pairCount);
  const declined = wilson(progress.declined, progress.pairCount);
  const levelItems = LEVELS.map((level) => ({
    key: level.key,
    label: level.label,
    value: progress.currentLevels?.[level.key] || 0,
    color: level.key === 'UNKNOWN' ? colors.unknown : colors.ramp[KNOWN_LEVELS.findIndex((item) => item.key === level.key)],
  }));
  const describeRows = [
    { key: 'questions', label: 'Câu hỏi / SV', unit: 'câu', value: engagement.questionsPerStudent },
    { key: 'sessions', label: 'Lượt học / SV', unit: 'lượt', value: engagement.sessionsPerStudent },
    { key: 'days', label: 'Số ngày hoạt động / SV', unit: 'ngày', value: engagement.activeDaysPerStudent },
    { key: 'seconds', label: 'Thời gian xử lý một yêu cầu AI', unit: 'giây', value: ai.responseSeconds },
    { key: 'stars', label: 'Điểm đánh giá của SV', unit: '1-5 sao', value: ratings.stars },
  ];
  return (
    <Section
      index={3}
      title="Kết quả học tập"
      question="Sinh viên có cần ít hỗ trợ hơn sau khi học với gia sư AI không?"
    >
      <p className="insight-lead">
        Ở mỗi lượt học, hệ thống xếp sinh viên vào một mức hỗ trợ: Hỗ trợ cao, Tiêu chuẩn hoặc Thử thách.
        Bảng dưới so sánh lượt học đầu tiên với lượt học gần nhất của từng sinh viên trong từng môn.
        Chuyển sang mức cần ít hỗ trợ hơn được xem là tiến bộ.
      </p>
      <div className="insight-stats">
        <Stat
          label="Cặp SV - môn đủ dữ liệu"
          metric="pairs"
          value={formatNumber(progress.pairCount)}
          detail="Có từ 2 lượt học đã xác định mức"
          n={progress.pairCount}
        />
        <Stat label="Cần ít hỗ trợ hơn (tiến bộ)" metric="improved" value={rateValue(improved)} detail={formatShare(improved, 'cặp SV - môn')} interval={improved} />
        <Stat label="Giữ nguyên mức" metric="same" value={rateValue(same)} detail={formatShare(same, 'cặp SV - môn')} interval={same} />
        <Stat label="Cần hỗ trợ nhiều hơn" metric="declined" value={rateValue(declined)} detail={formatShare(declined, 'cặp SV - môn')} interval={declined} />
      </div>
      <div className="insight-figures">
        <div className="insight-figure">
          <TransitionMatrix transitions={progress.transitions} colors={colors} />
        </div>
        <Figure number="Hình 7" title="Mức hỗ trợ hiện tại của sinh viên" note="Theo lượt học gần nhất của mỗi SV.">
          <LabelledBars ariaLabel="Số sinh viên theo mức hỗ trợ hiện tại" items={levelItems} emptyText="Chưa có lượt học nào." />
        </Figure>
        <div className="insight-figure insight-figure--wide">
          <table className="insight-table">
            <caption>
              <strong>Bảng 2.</strong> Thống kê mô tả (mức độ tham gia tính trên SV đã dùng gia sư AI).
            </caption>
            <thead>
              <tr>
                <th scope="col">Chỉ số</th>
                <th scope="col">Đơn vị</th>
                <th scope="col">n</th>
                <th scope="col">TB ± ĐLC</th>
                <th scope="col">Trung vị [Q1-Q3]</th>
                <th scope="col">Min-Max</th>
              </tr>
            </thead>
            <tbody>
              {describeRows.map((row) => (
                <tr key={row.key}>
                  <th scope="row">{row.label}</th>
                  <td>{row.unit}</td>
                  <td>{formatNumber(row.value?.n || 0)}</td>
                  <td>{meanSd(row.value)}</td>
                  <td>{medianIqr(row.value)}</td>
                  <td>{minMax(row.value)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </Section>
  );
}

const METHOD_NOTES = [
  ['Phạm vi', 'Tài khoản sinh viên đang hoạt động (không tính tài khoản bị khóa, đã xóa, giảng viên, quản trị). SV được tính khi có ghi danh môn học hoặc có hoạt động trong kỳ.'],
  ['Câu hỏi', 'Mỗi tin nhắn sinh viên gửi cho gia sư AI trong một môn học.'],
  ['Lượt học', 'Một phiên học với gia sư AI. Mức hỗ trợ của SV là mức của lượt học gần nhất.'],
  ['Yêu cầu AI', 'Mỗi lần hệ thống xử lý một câu hỏi (một trace). Gồm cả yêu cầu không gắn môn. Yêu cầu đang chạy chưa được tính.'],
  ['Khoảng tin cậy 95%', 'Có trong ghi chú (dấu i) của mỗi tỉ lệ, tính theo phương pháp Wilson. Khoảng càng rộng thì dữ liệu càng ít.'],
  ['Ít dữ liệu', `Hiện khi một con số tính trên dưới ${SMALL_SAMPLE} trường hợp: con số có thể thay đổi nhiều, chưa nên kết luận.`],
  ['TB ± ĐLC', 'Trung bình và độ lệch chuẩn mẫu (chia n - 1).'],
  ['Trung vị [Q1-Q3]', 'Trung vị và tứ phân vị thứ nhất, thứ ba (nội suy tuyến tính). Dùng cho dữ liệu lệch như thời gian và số câu hỏi.'],
  ['So với kỳ trước', 'Kỳ trước là cùng số ngày, ngay trước kỳ đang xem (ví dụ 01/12-31/12 so với 31/10-30/11). Tỉ lệ so bằng điểm phần trăm, số đếm so bằng chênh lệch và phần trăm thay đổi. Chỉ có khi đã chọn ngày bắt đầu hoặc học kỳ. Tỉ lệ SV dùng gia sư AI còn dưới 50% thì không ghi là tốt hơn dù có tăng. Khi ít dữ liệu, chênh lệch có thể chỉ là ngẫu nhiên.'],
  ['Biểu đồ theo thời gian', 'Theo ngày khi kỳ thống kê dài tối đa 45 ngày, theo tuần (bắt đầu thứ Hai) khi dài hơn. Ngày hoặc tuần không có hoạt động được tính là 0.'],
];

function comparePeriodText(previous) {
  if (!previous?.range) return 'Chọn ngày bắt đầu hoặc học kỳ để so với kỳ trước';
  const period = `${longDate(previous.range.from)} - ${longDate(previous.range.to)}`;
  if (previous.query?.isPending) return `Đang tải kỳ trước (${period})`;
  if (!previous.query?.data) return `Không tải được kỳ trước (${period})`;
  return period;
}

/**
 * The statistics overview: use, AI answer quality and learning outcome, with method notes.
 * previous = { range, query } of the period just before (optional) adds "so với kỳ trước" under each number.
 */
export default function InsightsOverview({ query, range, previous }) {
  if (query.isPending) return <Skeleton active paragraph={{ rows: 10 }} />;
  if (!query.data) {
    return <Alert type="error" showIcon title="Không tải được số liệu thống kê. Bấm Làm mới để thử lại." />;
  }
  const insights = query.data;
  const series = timeSeries(insights, range);
  const period = range.from || range.to
    ? `${range.from ? longDate(range.from) : 'đầu'} - ${range.to ? longDate(range.to) : 'nay'}`
    : series.points.length
      ? `Toàn bộ dữ liệu (${longDate(series.points[0].date)} - ${longDate(series.points[series.points.length - 1].date)})`
      : 'Toàn bộ dữ liệu';
  const previousData = previous?.range ? previous.query?.data : null;
  const compare = previousData
    ? { current: overviewMetrics(insights), previous: overviewMetrics(previousData), period: comparePeriodText(previous) }
    : null;
  return (
    <CompareContext.Provider value={compare}>
      <div className="insights">
        <div className="insight-meta">
          <span><strong>Kỳ thống kê:</strong> {period}</span>
          <span><strong>So với kỳ trước:</strong> {comparePeriodText(previous)}</span>
          <span><strong>Đơn vị phân tích:</strong> sinh viên</span>
          <span><strong>Cập nhật:</strong> {formatDateTime(query.dataUpdatedAt ? new Date(query.dataUpdatedAt).toISOString() : null)}</span>
        </div>
        <UsageSection insights={insights} series={series} />
        <QualitySection insights={insights} series={series} />
        <LearningSection insights={insights} />
        <Collapse
          className="insight-method"
          items={[{
            key: 'method',
            label: 'Định nghĩa chỉ số và phương pháp tính',
            children: (
              <dl>
                {METHOD_NOTES.map(([term, text]) => (
                  <div key={term}>
                    <dt>{term}</dt>
                    <dd>{text}</dd>
                  </div>
                ))}
              </dl>
            ),
          }]}
        />
      </div>
    </CompareContext.Provider>
  );
}
