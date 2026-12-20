import { Tooltip } from 'antd';
import { formatDateTime } from './courseFormat';

const NO_NAME = 'Lần này hệ thống chưa lưu tên người thực hiện, chỉ có thời gian.';

/** Who did something and when. Without a stored name only the time is shown; nothing at all gives '-'. */
export default function AuditCell({ name, time }) {
  if (!name && !time) return '-';
  if (!name) {
    return (
      <Tooltip title={NO_NAME}>
        <span className="admin-audit"><strong>{formatDateTime(time)}</strong></span>
      </Tooltip>
    );
  }
  return (
    <span className="admin-audit">
      <strong>{name}</strong>
      {time && <small>{formatDateTime(time)}</small>}
    </span>
  );
}
