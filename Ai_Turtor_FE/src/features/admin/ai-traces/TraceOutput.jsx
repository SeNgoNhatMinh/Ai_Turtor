import { useState } from 'react';
import { Alert, Segmented, Typography } from 'antd';
import MarkdownRenderer from '../../../components/markdown/MarkdownRenderer';

const { Text } = Typography;

const VIEWS = [
  { value: 'rendered', label: 'Như sinh viên thấy' },
  { value: 'raw', label: 'Văn bản gốc' },
];

/** One generated text from a trace: readable by default, raw on demand, never silently cut. */
export default function TraceOutput({ text, truncated = false, defaultView = 'rendered' }) {
  const [view, setView] = useState(defaultView);
  if (!text) return null;

  return (
    <div className="trace-output">
      <div className="trace-output__bar">
        <Segmented size="small" value={view} onChange={setView} options={VIEWS} />
        <Text
          type="secondary"
          className="trace-num"
          copyable={{ text, tooltips: ['Sao chép toàn bộ output', 'Đã sao chép'] }}
        >
          {text.length.toLocaleString('vi-VN')} ký tự
        </Text>
      </div>
      {truncated && (
        <Alert
          type="warning"
          showIcon
          className="trace-output__cut"
          message="Output này không đầy đủ"
          description="Phần cuối không được lưu: trace cũ chỉ giữ 1.200 ký tự đầu, trace mới giữ tối đa 20.000 ký tự."
        />
      )}
      {view === 'rendered' ? (
        <div className="trace-output__rendered">
          <MarkdownRenderer markdown={text} />
        </div>
      ) : (
        <pre className="trace-output__raw">{text}</pre>
      )}
    </div>
  );
}
