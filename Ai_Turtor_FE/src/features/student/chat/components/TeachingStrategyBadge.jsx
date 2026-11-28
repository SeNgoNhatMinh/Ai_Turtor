import { useState } from 'react';
import { Popover } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { FlaskConical, Target } from 'lucide-react';
import { tutorSessionApi } from '../../../../services/tutorSessionApi';
import './TeachingStrategyBadge.css';

/** Evidence list: each strategy's share of correct understanding checks for this student. */
export function TeachingStrategyEvidence({ summary, currentCode = '' }) {
  const rows = Array.isArray(summary?.strategies) ? summary.strategies : [];
  if (rows.length === 0) {
    return <p className="tsb-empty">Chưa có dữ liệu. Hãy trả lời câu “Kiểm tra hiểu” sau mỗi bài giảng.</p>;
  }
  return (
    <ul className="tsb-evidence" aria-label="Hiệu quả từng cách giảng">
      {rows.map((row) => {
        const percent = row.successPercent;
        return (
          <li key={row.code} className={row.best ? 'is-best' : ''}>
            <div className="tsb-evidence__label">
              <span>{row.name}</span>
              {row.best && <em>Hợp với bạn nhất</em>}
              {!row.best && row.code === currentCode && <em className="is-current">Câu này</em>}
            </div>
            <div className="tsb-evidence__bar" aria-hidden="true">
              <span style={{ width: `${percent ?? 0}%` }} />
            </div>
            <span className="tsb-evidence__value">
              {row.checks > 0 ? `${row.correct}/${row.checks} đúng` : 'Chưa thử'}
            </span>
          </li>
        );
      })}
    </ul>
  );
}

/**
 * Chip under an AI answer naming the teaching strategy used for it, with
 * the reason (still being tried, or proven for this student). Opening it
 * shows the student's own evidence for every strategy.
 */
export default function TeachingStrategyBadge({ strategy, studentId, courseId }) {
  const [open, setOpen] = useState(false);
  const summaryQuery = useQuery({
    queryKey: ['student', 'teaching-strategies', studentId, courseId],
    queryFn: ({ signal }) => tutorSessionApi.getStudentTeachingStrategies(studentId, courseId, { signal }),
    enabled: Boolean(open && studentId && courseId),
    staleTime: 15_000,
  });
  if (!strategy?.code) return null;
  const Icon = strategy.exploring ? FlaskConical : Target;
  const content = (
    <div className="tsb-popover">
      <p className="tsb-popover__reason">{strategy.reason}</p>
      <p className="tsb-popover__how">
        AI thử nhiều cách giảng khác nhau và đo xem sau mỗi cách bạn trả lời câu “Kiểm tra hiểu” đúng bao nhiêu,
        rồi ưu tiên cách giúp bạn hiểu bài nhất.
      </p>
      {summaryQuery.isPending && open ? (
        <p className="tsb-empty">Đang tải…</p>
      ) : summaryQuery.isError ? (
        <p className="tsb-empty">Chưa tải được số liệu.</p>
      ) : (
        <TeachingStrategyEvidence summary={summaryQuery.data} currentCode={strategy.code} />
      )}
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
    >
      <button
        type="button"
        className={`tsb-chip${strategy.exploring ? ' is-exploring' : ' is-proven'}`}
        aria-label={`Cách giảng: ${strategy.name}. ${strategy.reason}`}
      >
        <Icon size={13} aria-hidden="true" />
        <span>Cách giảng: <strong>{strategy.name}</strong></span>
        <span className="tsb-chip__state">{strategy.exploring ? 'đang thử' : 'hợp với bạn'}</span>
      </button>
    </Popover>
  );
}
