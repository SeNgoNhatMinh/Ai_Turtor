import { useMemo } from 'react';
import { Card, Grid, Tag, Typography } from 'antd';
import SearchableTable from '../../../components/common/SearchableTable';
import { formatCacheDateTime, formatCachePercent, formatCacheShortTime } from '../cacheFormat';
import { CACHE_HIT_LABELS } from '../cacheStatus';

const { Link, Text } = Typography;

const formatMs = (value) => (Number.isFinite(value) ? `${value} ms` : '—');

export default function CacheHitAuditTable({
  hits = [],
  entries = [],
  loading = false,
  failed = false,
  onOpenEntry,
}) {
  const wideTable = Grid.useBreakpoint().md;
  // The log stores the cache id; the question it answered is what a reviewer recognises.
  const rows = useMemo(() => {
    const questions = new Map(entries.map((entry) => [entry.id, entry.question]));
    return hits.map((hit) => ({ ...hit, question: questions.get(hit.matchedCacheId) || '' }));
  }, [entries, hits]);

  const columns = [
    {
      title: 'Thời điểm',
      dataIndex: 'createdAt',
      width: 116,
      render: (value) => (
        <Text className="answer-cache-num" title={formatCacheDateTime(value)}>{formatCacheShortTime(value)}</Text>
      ),
    },
    {
      title: 'Câu hỏi đã khớp',
      key: 'question',
      render: (_, row) => (row.question ? (
        <Link className="answer-cache-hit__question" onClick={() => onOpenEntry?.(row.matchedCacheId)}>
          {row.question}
        </Link>
      ) : (
        <Text type="secondary">
          Không có trong danh sách đang xem
          {row.matchedCacheId && <Text type="secondary" code>{row.matchedCacheId.slice(0, 8)}</Text>}
        </Text>
      )),
    },
    {
      title: 'Loại',
      dataIndex: 'hitType',
      width: 196,
      responsive: ['md'],
      render: (value) => (
        value ? <Tag color={value === 'EXACT' ? 'green' : 'blue'}>{CACHE_HIT_LABELS[value] || value}</Tag> : '—'
      ),
    },
    {
      title: 'Độ tương đồng',
      dataIndex: 'similarity',
      width: 124,
      align: 'right',
      responsive: ['lg'],
      render: (value) => <span className="answer-cache-num">{formatCachePercent(value, 1)}</span>,
    },
    {
      title: 'Tra cache',
      dataIndex: 'cacheLookupMs',
      width: 96,
      align: 'right',
      responsive: ['lg'],
      render: (value) => <span className="answer-cache-num">{formatMs(value)}</span>,
    },
    {
      title: 'Backend xử lý',
      dataIndex: 'backendProcessingMs',
      width: 120,
      align: 'right',
      responsive: ['lg'],
      render: (value) => <span className="answer-cache-num">{formatMs(value)}</span>,
    },
  ];

  return (
    <Card
      className="answer-cache-table-card"
      title="Lượt dùng lại gần đây"
      extra={wideTable && <Text type="secondary">Thời gian đo ở backend, không gồm truyền mạng</Text>}
    >
      <SearchableTable
        rowKey={(row) => row.id || `${row.matchedCacheId}-${row.createdAt}`}
        size="small"
        tableLayout="fixed"
        loading={loading}
        dataSource={rows}
        columns={columns}
        searchKeys={['question', 'matchedCacheId']}
        searchPlaceholder="Tìm theo câu hỏi"
        scroll={{ x: wideTable ? 760 : undefined, y: undefined }}
        pagination={{ pageSize: 10, showSizeChanger: false, hideOnSinglePage: true }}
        locale={{ emptyText: failed ? 'Không tải được lịch sử tái sử dụng.' : 'Chưa ghi nhận lượt tái sử dụng.' }}
      />
    </Card>
  );
}
