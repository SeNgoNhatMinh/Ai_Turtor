import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Alert, Descriptions, Drawer, Skeleton, Tag, Typography } from 'antd';
import { adminAiLogsApi } from '../../../services/adminAiLogsApi';
import TraceId from './TraceId';
import TraceOutput from './TraceOutput';
import {
  CONTENT_RECORD_IDS,
  contentRecord,
  formatClock,
  formatDay,
  formatDuration,
  formatOffset,
  stageLabel,
  traceStatus,
  workerLabel,
  workerSpans,
} from './traceFormat';

const { Text, Title } = Typography;

function StatusTag({ status }) {
  const meta = traceStatus(status);
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

function Waterfall({ spans, totalMs }) {
  const total = Math.max(1, totalMs || 0, ...spans.map((span) => span.offsetMs + span.spanMs));
  return (
    <ol className="trace-waterfall" aria-label="Thời gian chạy của từng worker">
      {spans.map((span) => {
        const label = workerLabel(span.workerId, span.workerName);
        const meta = traceStatus(span.status);
        const left = Math.min(100, (span.offsetMs / total) * 100);
        const width = Math.max(0.8, Math.min(100 - left, (span.spanMs / total) * 100));
        return (
          <li key={span.workerId} className="trace-waterfall__row">
            <div className="trace-waterfall__label">
              <Text strong>{label.name}</Text>
              {span.model && <Text type="secondary" className="trace-waterfall__model">{span.model}</Text>}
            </div>
            <div className="trace-waterfall__track">
              <span
                className={`trace-waterfall__bar trace-waterfall__bar--${meta.color}`}
                style={{ left: `${left}%`, width: `${width}%` }}
              />
            </div>
            <div className="trace-waterfall__meta">
              <Text className="trace-num">{formatDuration(span.spanMs)}</Text>
              <StatusTag status={span.status} />
            </div>
          </li>
        );
      })}
    </ol>
  );
}

function eventTitle(event) {
  const worker = workerLabel(event.workerId, event.workerName).name;
  const stage = stageLabel(event.stage);
  // "Worker 2 · Sinh quiz" already names its stage; don't repeat it.
  return worker.toLowerCase().includes(stage.toLowerCase()) ? worker : `${worker} · ${stage}`;
}

function buildTimeline(trace) {
  const start = new Date(trace.startedAt || 0).getTime();
  const workerItems = (trace.events || []).map((event) => ({
    key: `e-${event.id}`,
    at: event.createdAt,
    title: eventTitle(event),
    status: event.status,
    detail: event.detail,
    durationMs: String(event.status || '').toUpperCase() === 'STARTED' ? null : event.durationMs,
    // The question and the final answer are read in "Hỏi & đáp"; the timeline only marks when they happened.
    output: ['request', 'final-answer'].includes(event.workerId) ? null : (event.output || event.outputPreview),
    outputTruncated: Boolean(event.outputTruncated),
    contentRecord: CONTENT_RECORD_IDS.includes(event.workerId),
  }));
  const harnessItems = (trace.harnessLogs || []).map((log) => ({
    key: `h-${log.id}`,
    at: log.createdAt,
    title: [log.nodeName, log.eventType].filter(Boolean).join(' · ') || 'Harness',
    status: log.status,
    detail: [
      log.mode && `Route ${log.mode}`,
      log.metadata?.subIntent && `ý định ${log.metadata.subIntent}`,
      log.errorType,
      log.errorMessage,
    ].filter(Boolean).join(' · '),
    durationMs: log.metadata?.latencyMs,
  }));
  const base = start || new Date([...workerItems, ...harnessItems][0]?.at || 0).getTime();
  return [...harnessItems, ...workerItems]
    .map((item) => ({ ...item, offsetMs: new Date(item.at).getTime() - base }))
    .sort((a, b) => a.offsetMs - b.offsetMs);
}

export default function TraceDetailDrawer({ traceId, onClose }) {
  const query = useQuery({
    queryKey: ['admin', 'ai-trace', traceId],
    queryFn: ({ signal }) => adminAiLogsApi.getTrace(traceId, { signal }),
    retry: false,
    enabled: Boolean(traceId),
    refetchInterval: (state) => (state.state.data?.status === 'RUNNING' ? 4000 : false),
  });
  const trace = query.data;
  const spans = useMemo(() => workerSpans(trace?.events || [], trace?.startedAt), [trace]);
  const timeline = useMemo(() => (trace ? buildTimeline(trace) : []), [trace]);
  const question = useMemo(() => contentRecord(trace?.events, 'request'), [trace]);
  const finalAnswer = useMemo(() => contentRecord(trace?.events, 'final-answer'), [trace]);
  const problems = timeline.filter((item) => ['FAILED', 'ERROR', 'REJECTED', 'TIMED_OUT'].includes(String(item.status || '').toUpperCase()));

  return (
    <Drawer
      open={Boolean(traceId)}
      onClose={onClose}
      width="min(760px, 100vw)"
      destroyOnHidden
      className="trace-drawer"
      title={(
        <div className="trace-drawer__title">
          <span>Chi tiết yêu cầu AI</span>
          {trace && <StatusTag status={trace.status} />}
        </div>
      )}
    >
      {query.isPending && <Skeleton active paragraph={{ rows: 8 }} />}
      {query.isError && (
        <Alert
          type="error"
          showIcon
          message="Không tải được trace"
          description={query.error?.message || 'Trace có thể đã bị xoá hoặc backend chưa có endpoint mới.'}
        />
      )}
      {trace && (
        <div className="trace-drawer__body">
          <section className="trace-drawer__id">
            <Text type="secondary">Trace ID</Text>
            <TraceId value={trace.traceId} full />
          </section>

          {problems.length > 0 && (
            <Alert
              type={problems.some((item) => item.status !== 'TIMED_OUT') ? 'error' : 'warning'}
              showIcon
              message={`${problems.length} bước gặp sự cố`}
              description={problems.map((item) => `${item.title}${item.detail ? `: ${item.detail}` : ''}`).join(' — ')}
            />
          )}

          <Descriptions size="small" column={{ xs: 1, sm: 2 }} bordered className="trace-drawer__facts">
            <Descriptions.Item label="Bắt đầu">
              {formatClock(trace.startedAt)} <Text type="secondary">{formatDay(trace.startedAt)}</Text>
            </Descriptions.Item>
            <Descriptions.Item label="Tổng thời gian">
              <span className="trace-num">{formatDuration(trace.durationMs)}</span>
            </Descriptions.Item>
            <Descriptions.Item label="Sinh viên">
              {trace.studentCode || trace.studentName
                ? [trace.studentCode, trace.studentName].filter(Boolean).join(' · ')
                : <Text type="secondary">Không ghi nhận</Text>}
            </Descriptions.Item>
            <Descriptions.Item label="Môn / lớp">
              {[trace.courseId, trace.classId].filter(Boolean).join(' / ') || '—'}
            </Descriptions.Item>
            <Descriptions.Item label="Route">
              {[trace.mode, trace.subIntent].filter(Boolean).join(' · ') || '—'}
            </Descriptions.Item>
            <Descriptions.Item label="Số sự kiện">
              <span className="trace-num">{(trace.events?.length || 0) + (trace.harnessLogs?.length || 0)}</span>
            </Descriptions.Item>
            {trace.sessionId && (
              <Descriptions.Item label="Session" span={2}>
                <TraceId value={trace.sessionId} />
              </Descriptions.Item>
            )}
          </Descriptions>

          <section>
            <Title level={5} className="trace-drawer__heading">Hỏi &amp; đáp</Title>
            {question || finalAnswer ? (
              <div className="trace-qa">
                {question && (
                  <div className="trace-qa__question">
                    <Text type="secondary">Câu hỏi đưa vào tutor</Text>
                    <p>{question.text}</p>
                  </div>
                )}
                {finalAnswer ? (
                  <div>
                    <Text type="secondary">Câu trả lời gửi sinh viên</Text>
                    <TraceOutput text={finalAnswer.text} truncated={finalAnswer.truncated} />
                  </div>
                ) : (
                  <Alert
                    type="info"
                    showIcon
                    message="Không có câu trả lời bài giảng"
                    description="Yêu cầu này dừng trước khi ghép câu trả lời: bị từ chối, lấy từ cache, chuyển mentor hoặc lỗi. Xem dòng sự kiện bên dưới."
                  />
                )}
              </div>
            ) : (
              <Text type="secondary">
                Trace này ghi trước khi hệ thống lưu câu hỏi và câu trả lời cuối. Output thô của từng worker vẫn có ở dòng sự kiện.
              </Text>
            )}
          </section>

          {spans.length > 0 && (
            <section>
              <Title level={5} className="trace-drawer__heading">Worker</Title>
              <Waterfall spans={spans} totalMs={trace.durationMs} />
            </section>
          )}

          <section>
            <Title level={5} className="trace-drawer__heading">Dòng sự kiện</Title>
            <ol className="trace-timeline">
              {timeline.map((item) => {
                const meta = traceStatus(item.status);
                return (
                  <li key={item.key} className={`trace-timeline__item trace-timeline__item--${meta.color}`}>
                    <span className="trace-timeline__offset trace-num">{formatOffset(item.offsetMs)}</span>
                    <div className="trace-timeline__content">
                      <div className="trace-timeline__head">
                        <Text strong>{item.title}</Text>
                        <StatusTag status={item.status} />
                        {item.durationMs != null && (
                          <Text type="secondary" className="trace-num">{formatDuration(item.durationMs)}</Text>
                        )}
                      </div>
                      {item.detail && <Text type="secondary" className="trace-timeline__detail">{item.detail}</Text>}
                      {item.output && (
                        <details className="trace-timeline__output">
                          <summary>
                            {item.contentRecord ? 'Xem nội dung' : 'Xem output thô của worker'}
                            <span className="trace-num"> · {item.output.length.toLocaleString('vi-VN')} ký tự</span>
                            {item.outputTruncated && <Tag color="warning" className="trace-timeline__cut">bị cắt</Tag>}
                          </summary>
                          <TraceOutput text={item.output} truncated={item.outputTruncated} defaultView="raw" />
                        </details>
                      )}
                    </div>
                  </li>
                );
              })}
            </ol>
          </section>
        </div>
      )}
    </Drawer>
  );
}
