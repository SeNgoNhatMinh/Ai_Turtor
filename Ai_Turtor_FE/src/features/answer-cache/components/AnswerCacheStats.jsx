import { Card, Col, Row, Statistic, Tag, Tooltip, Typography } from 'antd';
import { formatCachePercent } from '../cacheFormat';
import { CACHE_HIT_LABELS } from '../cacheStatus';

const { Text } = Typography;

function CacheConfigTags({ diagnostics, loading }) {
  if (!diagnostics) {
    return (
      <Tag color={loading ? 'default' : 'warning'}>
        {loading ? 'Đang đọc cấu hình cache…' : 'Không đọc được cấu hình cache'}
      </Tag>
    );
  }
  const redis = !diagnostics.redisEnabled ? 'Redis đã tắt'
    : diagnostics.redisAvailable ? 'Redis sẵn sàng' : 'Redis mất kết nối';
  const semantic = diagnostics.semanticEnabled && diagnostics.enabled;
  return (
    <span className="answer-cache-config">
      <Tag color={diagnostics.enabled ? 'success' : 'default'}>
        Cache {diagnostics.enabled ? 'đang bật' : 'đã tắt'}
      </Tag>
      <Tooltip title={diagnostics.enabled
        ? 'Câu hỏi khớp chính xác được tra Redis trước, rồi MongoDB khi Redis không có bản dùng được.'
        : undefined}
      >
        <Tag color={diagnostics.redisEnabled && !diagnostics.redisAvailable ? 'warning' : 'default'}>{redis}</Tag>
      </Tooltip>
      <Tooltip title={semantic
        ? `Semantic sớm từ ${formatCachePercent(diagnostics.semanticEarlyMinSimilarity)}, đối chiếu nguồn từ ${formatCachePercent(diagnostics.semanticVerifiedMinSimilarity)} độ tương đồng.`
        : undefined}
      >
        <Tag>Semantic {semantic ? 'đang bật' : 'đã tắt'}</Tag>
      </Tooltip>
    </span>
  );
}

export default function AnswerCacheStats({ stats, failed, diagnostics, diagnosticsLoading }) {
  const hits = stats?.hitsLast24Hours;
  const processingMs = hits > 0 ? stats.averageBackendProcessingMsLast24Hours : null;
  const lookupMs = hits > 0 ? stats.averageCacheLookupMsLast24Hours : null;
  const items = [
    { title: 'Mục đã lưu', value: stats?.total },
    { title: 'Tái sử dụng 24 giờ', value: hits },
    { title: 'Tra cache TB 24 giờ', value: lookupMs, unit: 'ms' },
    { title: 'Xử lý TB 24 giờ', value: processingMs, unit: 'ms' },
  ];
  const hitTypes = Object.entries(stats?.hitsByTypeLast24Hours || {})
    .filter(([, count]) => Number(count) > 0)
    .map(([type, count]) => `${CACHE_HIT_LABELS[type] || type} ${count}`);

  return (
    <Card size="small" className="answer-cache-stats">
      <Row gutter={[16, 12]}>
        {items.map(({ title, value, unit }) => (
          <Col xs={12} md={6} key={title}>
            <Statistic
              title={title}
              value={value == null ? '—' : value}
              precision={unit && value != null ? 1 : undefined}
              suffix={value == null ? undefined : unit}
            />
          </Col>
        ))}
      </Row>
      <div className="answer-cache-stats__footer">
        <CacheConfigTags diagnostics={diagnostics} loading={diagnosticsLoading} />
        {failed ? (
          <Text type="warning">Không tải được thống kê cache.</Text>
        ) : stats && (
          <Text type="secondary">
            Tổng {stats.totalReuseCount} lượt tái sử dụng
            {hitTypes.length > 0 && ` · 24 giờ qua: ${hitTypes.join(', ')}`}
          </Text>
        )}
      </div>
    </Card>
  );
}
