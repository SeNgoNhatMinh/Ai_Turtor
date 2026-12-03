import { Tooltip, Typography } from 'antd';
import { shortTraceId } from './traceFormat';

const { Text } = Typography;

/**
 * A trace ID shown the way people use it: short and monospace in lists (the
 * full value is in the tooltip and the copy button), whole and wrappable in
 * detail views.
 */
export default function TraceId({ value, full = false, className = '' }) {
  if (!value) return <Text type="secondary">—</Text>;
  const label = full ? value : shortTraceId(value);
  const content = (
    <Text
      className={`trace-id ${full ? 'trace-id--full' : ''} ${className}`.trim()}
      copyable={{ text: value, tooltips: ['Sao chép trace ID', 'Đã sao chép'] }}
    >
      <code aria-label={`Trace ID ${value}`}>{label}</code>
    </Text>
  );
  return full ? content : <Tooltip title={<code className="trace-id__tooltip">{value}</code>}>{content}</Tooltip>;
}
