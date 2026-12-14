import { Tag, Typography } from 'antd';

const { Text, Title } = Typography;

const OUTCOMES = {
  DELIVER: { color: 'green', label: 'Giao bài' },
  NOT_COVERED: { color: 'orange', label: 'Tài liệu không dạy nội dung được hỏi' },
  NO_TEACHABLE_BODY: { color: 'orange', label: 'Không còn bài sau khi bỏ phần không có trong tài liệu' },
  CHECK_FAILED: { color: 'red', label: 'Không có phán quyết hợp lệ sau lần thử lại' },
};

const SUPPORT = {
  SUPPORTED: { color: 'green', label: 'Có trong tài liệu' },
  UNSUPPORTED: { color: 'red', label: 'Không có trong tài liệu' },
  NO_CLAIM: { color: 'default', label: 'Không nêu dữ kiện' },
};

const PART_NAMES = { lesson: 'Bài chính' };

const shorten = (text, max = 180) => {
  const value = String(text || '');
  return value.length > max ? `${value.slice(0, max - 1)}…` : value;
};

function OutcomeLine({ outcome }) {
  const meta = OUTCOMES[outcome.outcome] || { color: 'default', label: outcome.outcome };
  const removed = outcome.removed || [];
  return (
    <li className="trace-grounding__outcome">
      <Text strong>{PART_NAMES[outcome.part] || outcome.part}</Text>
      <Tag color={meta.color}>{meta.label}</Tag>
      {outcome.units != null && (
        <Text type="secondary" className="trace-num">
          {removed.length > 0
            ? `bỏ ${removed.length}/${outcome.units} đơn vị: ${removed.join(', ')}`
            : `${outcome.units} đơn vị, không bỏ đơn vị nào`}
        </Text>
      )}
    </li>
  );
}

function CheckPart({ check, material }) {
  return (
    <div className="trace-grounding__check">
      <div className="trace-grounding__check-head">
        <Text strong>{check.label}</Text>
        {check.failed && <Tag color="red">Không có phán quyết hợp lệ</Tag>}
        {check.covered === true && <Tag color="green">Tài liệu có dạy nội dung được hỏi</Tag>}
        {check.covered === false && <Tag color="orange">Tài liệu không dạy nội dung được hỏi</Tag>}
        {check.truncated && <Tag>Output đã bị cắt</Tag>}
      </div>
      {material && <Text type="secondary" className="trace-grounding__material">{material.label}</Text>}
      {check.failed && check.problem && (
        <Text type="secondary" className="trace-grounding__problem">{check.problem}</Text>
      )}
      {!check.readable && (
        <Text type="secondary">Không đọc được phán quyết đã ghi; xem output trong dòng sự kiện.</Text>
      )}
      {check.readable && check.units.length > 0 && (
        <table className="trace-grounding__units">
          <thead>
            <tr>
              <th scope="col">Đơn vị</th>
              <th scope="col">Kết luận</th>
              <th scope="col">Đoạn dẫn</th>
              <th scope="col">Nội dung</th>
            </tr>
          </thead>
          <tbody>
            {check.units.map((unit) => {
              const meta = SUPPORT[unit.support];
              return (
                <tr key={unit.id}>
                  <td className="trace-num trace-grounding__unit-id">{unit.id}</td>
                  <td className="trace-grounding__verdict">
                    {meta ? <Tag color={meta.color}>{meta.label}</Tag> : <Text type="secondary">—</Text>}
                  </td>
                  <td className="trace-num trace-grounding__evidence">{unit.evidence.join(', ') || '—'}</td>
                  <td title={unit.text}>{shorten(unit.text)}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
      {check.writer && !check.writer.recorded && (
        <Text type="secondary">Chưa ghi được tài liệu mô hình viết bài đã đọc.</Text>
      )}
      {check.writer?.recorded && check.writer.unread.length > 0 && (
        <Text type="secondary">Mô hình viết bài không đọc các đoạn: {check.writer.unread.join(', ')}</Text>
      )}
      {check.writer?.unreadOnly?.length > 0 && (
        <Text type="warning">
          Chỉ được chứng minh bằng đoạn mô hình viết bài không đọc: {check.writer.unreadOnly.join(', ')}
        </Text>
      )}
    </div>
  );
}

/** The grounding check of one trace, from the events the backend recorded; admin view only. */
export default function GroundingCheckSection({ summary }) {
  if (!summary) return null;
  const materialFor = (part) => summary.checkMaterial.find((item) => item.part === part);
  return (
    <section className="trace-grounding" aria-label="Kiểm chứng bám tài liệu">
      <Title level={5} className="trace-drawer__heading">Kiểm chứng</Title>
      {summary.outcomes.length > 0 && (
        <ul className="trace-grounding__outcomes">
          {summary.outcomes.map((outcome) => <OutcomeLine key={outcome.key} outcome={outcome} />)}
        </ul>
      )}
      {summary.writerMaterial.map((item) => (
        <Text key={item.key} type="secondary" className="trace-grounding__material">{item.label}</Text>
      ))}
      {summary.checks.map((check) => (
        <CheckPart key={check.key} check={check} material={materialFor(check.part)} />
      ))}
    </section>
  );
}
