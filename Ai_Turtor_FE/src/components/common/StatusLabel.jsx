import { Tag } from 'antd';
import { getStatusMeta } from '../../utils/statusLabels';

export default function StatusLabel({ status, className = '', label }) {
  const item = getStatusMeta(status);
  return <Tag className={className} color={item.color}>{label || item.label}</Tag>;
}
