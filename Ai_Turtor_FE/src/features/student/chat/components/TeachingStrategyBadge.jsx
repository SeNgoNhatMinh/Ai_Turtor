import { useState } from 'react';
import { Popover } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { CircleDashed, FlaskConical, Target } from 'lucide-react';
import { tutorSessionApi } from '../../../../services/tutorSessionApi';
import './TeachingStrategyBadge.css';

// "Best for you" also needs a passing record; older backends marked the only
// strategy with 3 checks as best even at 0/3.
const isProvenBest = (row) => Boolean(row.best) && row.checks > 0 && (row.successPercent ?? 0) >= 50;

/** Right-hand value: result when checked, otherwise where the strategy stands. */
function EvidenceValue({ row }) {
  if (row.checks > 0) {
    return (
      <span className="tsb-evidence__value">
        <strong>{row.successPercent ?? 0}%</strong>
        <small>{row.correct}/{row.checks} câu đúng</small>
      </span>
    );
  }
  if (row.uses > 0) {
    return (
      <span className="tsb-evidence__value is-waiting">
        <strong>Chờ kiểm tra</strong>
        <small>đã dùng {row.uses} lần</small>
      </span>
    );
  }
  return (
    <span className="tsb-evidence__value is-unused">
      <strong>Chưa dùng</strong>
    </span>
  );
}

/** Evidence list: each strategy's share of correct understanding checks for this student. */
export function TeachingStrategyEvidence({ summary, currentCode = '', showStudentHint = false }) {
  const rows = Array.isArray(summary?.strategies) ? summary.strategies : [];
  const awaitingCheck = showStudentHint && rows.some((row) => row.uses > 0) && rows.every((row) => !row.checks);
  if (rows.length === 0) {
    return <p className="tsb-empty">Chưa có dữ liệu. Hãy trả lời câu “Kiểm tra hiểu” sau mỗi bài giảng.</p>;
  }
  return (
    <>
      {awaitingCheck && (
        <p className="tsb-hint">Trả lời câu “Kiểm tra hiểu” bên dưới câu trả lời để AI biết cách giảng này có hợp với bạn không.</p>
      )}
      <ul className="tsb-evidence" aria-label="Hiệu quả từng cách giảng">
        {rows.map((row) => {
          const best = isProvenBest(row);
          const current = row.code === currentCode;
          const state = row.checks > 0 ? 'checked' : row.uses > 0 ? 'waiting' : 'unused';
          return (
            <li key={row.code} className={`tsb-evidence__row is-${state}${best ? ' is-best' : ''}${current ? ' is-current' : ''}`}>
              <div className="tsb-evidence__label">
                <span className="tsb-evidence__name">{row.name}</span>
                {best && <em className="tsb-tag tsb-tag--best">Hợp nhất</em>}
                {current && <em className="tsb-tag tsb-tag--current">Câu này</em>}
              </div>
              <EvidenceValue row={row} />
              <div className="tsb-evidence__bar" aria-hidden="true">
                <span style={{ width: `${row.checks > 0 ? Math.max(row.successPercent ?? 0, 2) : 0}%` }} />
              </div>
            </li>
          );
        })}
      </ul>
    </>
  );
}

const PENDING_REASON = 'Câu này AI chưa áp dụng cách giảng riêng (ví dụ lời chào, lộ trình học, '
  + 'câu hỏi cần giảng viên, hoặc AI chưa đủ dữ liệu để chọn). Trả lời câu “Kiểm tra hiểu” để AI chọn cách giảng hợp với bạn.';

/** What the chip shows: the applied strategy, or a "not applied yet" state. */
function chipState(strategy) {
  if (!strategy?.code) {
    return {
      tone: 'is-pending', Icon: CircleDashed, name: 'Chưa áp dụng',
      state: 'chờ dữ liệu', title: 'Chưa áp dụng', reason: PENDING_REASON, code: '',
    };
  }
  return {
    tone: strategy.exploring ? 'is-exploring' : 'is-proven',
    Icon: strategy.exploring ? FlaskConical : Target,
    name: strategy.name || strategy.code,
    state: strategy.exploring ? 'đang thử' : 'hợp với bạn',
    title: strategy.exploring ? 'Đang thử' : 'Hợp với bạn',
    reason: strategy.reason || '',
    code: strategy.code,
  };
}

/**
 * Chip under every AI answer: the teaching strategy used for it and why (being tried to
 * gather evidence, or proven for this student), or "not applied yet" when the answer had
 * none. Opening it shows the student's own evidence for every strategy.
 */
export default function TeachingStrategyBadge({ strategy, studentId, courseId }) {
  const [open, setOpen] = useState(false);
  const summaryQuery = useQuery({
    queryKey: ['student', 'teaching-strategies', studentId, courseId],
    queryFn: ({ signal }) => tutorSessionApi.getStudentTeachingStrategies(studentId, courseId, { signal }),
    enabled: Boolean(open && studentId && courseId),
    staleTime: 15_000,
  });
  const chip = chipState(strategy);
  const { Icon } = chip;
  const totalChecks = Number(summaryQuery.data?.totalChecks) || 0;
  const content = (
    <div className="tsb-popover">
      <section className={`tsb-current ${chip.tone}`}>
        <span className="tsb-current__icon"><Icon size={16} aria-hidden="true" /></span>
        <div>
          <div className="tsb-current__title">
            <strong>{chip.name}</strong>
            <span className="tsb-current__state">{chip.title}</span>
          </div>
          {chip.reason && <p>{chip.reason}</p>}
        </div>
      </section>

      <div className="tsb-section-head">
        <span>Kết quả từng cách giảng</span>
        {totalChecks > 0 && <span className="tsb-section-head__meta">{totalChecks} lần kiểm tra</span>}
      </div>

      {summaryQuery.isPending && open ? (
        <p className="tsb-empty">Đang tải…</p>
      ) : summaryQuery.isError ? (
        <p className="tsb-empty">Chưa tải được số liệu.</p>
      ) : (
        <TeachingStrategyEvidence summary={summaryQuery.data} currentCode={chip.code} showStudentHint />
      )}

      <p className="tsb-popover__how">
        AI thử lần lượt nhiều cách giảng, xem sau mỗi cách bạn trả lời câu “Kiểm tra hiểu” đúng bao nhiêu,
        rồi ưu tiên cách giúp bạn hiểu bài nhất.
      </p>
    </div>
  );
  return (
    <Popover
      content={content}
      title="AI đang dạy bạn theo cách nào"
      trigger="click"
      open={open}
      onOpenChange={setOpen}
      placement="topLeft"
      classNames={{ root: 'tsb-popover-root' }}
    >
      <button
        type="button"
        className={`tsb-chip ${chip.tone}`}
        aria-label={`Cách giảng: ${chip.name}. ${chip.reason}`.trim()}
      >
        <Icon size={13} aria-hidden="true" />
        <span>Cách giảng: <strong>{chip.name}</strong></span>
        <span className="tsb-chip__state">{chip.state}</span>
      </button>
    </Popover>
  );
}
