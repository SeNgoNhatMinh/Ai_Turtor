import { useMemo, useState } from 'react';
import {
  Alert,
  Card,
  Form,
  Grid,
  Input,
  Modal,
  Segmented,
  Space,
  Tag,
  Typography,
} from 'antd';
import { CheckCircle2, Edit3, Eye, PowerOff, Trash2, X } from 'lucide-react';
import ActionButton from '../../../components/common/ActionButton';
import EntityActionMenu from '../../../components/common/EntityActionMenu';
import SearchableTable from '../../../components/common/SearchableTable';
import { confirmAction, confirmDanger } from '../../../components/common/confirmDialog';
import CachedAnswerPreview from './CachedAnswerPreview';
import { formatCacheDateTime as formatDateTime, formatCachePercent, formatCacheShortTime } from '../cacheFormat';
import {
  CACHE_REVIEW_STATUS,
  CACHE_STATUS_FILTERS,
  cacheApprovalLabel,
  needsReReview,
} from '../cacheStatus';

const { Paragraph, Text } = Typography;
const { TextArea } = Input;

function ReviewStatusTags({ entry }) {
  const status = entry.reviewStatus;
  const meta = CACHE_REVIEW_STATUS[status] || { label: status || '—', color: 'default' };
  return (
    <Space wrap size={[0, 4]}>
      <Tag color={meta.color}>{meta.label}</Tag>
      {needsReReview(entry) && <Tag color="warning">Cần duyệt lại</Tag>}
    </Space>
  );
}

export default function AnswerCacheTable({
  entries,
  loading,
  error,
  mutationKey,
  detailId,
  onDetailChange,
  onApprove,
  onCorrect,
  onDisable,
  onDelete,
}) {
  const [statusFilter, setStatusFilter] = useState('');
  const detailEntry = entries.find((entry) => entry.id === detailId);
  const setDetailId = (id) => onDetailChange?.(id);
  const statusCounts = useMemo(() => Object.fromEntries(CACHE_STATUS_FILTERS.map(({ value, matches }) => [
    value, entries.filter(matches).length,
  ])), [entries]);
  const visibleEntries = useMemo(() => {
    const filter = CACHE_STATUS_FILTERS.find(({ value }) => value === statusFilter);
    return filter ? entries.filter(filter.matches) : entries;
  }, [entries, statusFilter]);
  const [correctEntry, setCorrectEntry] = useState(null);
  const [form] = Form.useForm();
  const wideTable = Grid.useBreakpoint().md;
  const anyMutationRunning = Boolean(mutationKey);

  const openCorrectModal = (entry) => {
    setCorrectEntry(entry);
    form.setFieldsValue({
      correctedAnswer: entry.answer || '',
      notes: entry.seniorReviewNotes || '',
    });
  };

  const closeCorrectModal = () => {
    setCorrectEntry(null);
    form.resetFields();
  };

  const saveCorrection = async (values) => {
    if (!correctEntry?.id) return;
    const saved = await onCorrect?.(
      correctEntry.id,
      String(values.correctedAnswer || '').trim(),
      String(values.notes || '').trim(),
    );
    if (saved) closeCorrectModal();
  };

  const handleAction = async (key, entry) => {
    if (!entry?.id || anyMutationRunning) return;
    if (key === 'view') {
      setDetailId(entry.id);
      return;
    }
    if (key === 'approve') {
      confirmAction({
        title: `${cacheApprovalLabel(entry)} cache câu trả lời?`,
        content: 'Kiểm tra nội dung và nguồn theo giáo trình hiện tại trước khi xác nhận duyệt.',
        okText: cacheApprovalLabel(entry),
        onOk: async () => {
          if (await onApprove?.(entry.id)) setDetailId(null);
        },
      });
      return;
    }
    if (key === 'correct') {
      openCorrectModal(entry);
      return;
    }
    if (key === 'disable') {
      confirmDanger({
        title: 'Tắt cache câu trả lời?',
        content: 'Tạm ngừng tái sử dụng câu trả lời đã lưu. Bạn có thể bật lại bằng thao tác duyệt.',
        okText: 'Tắt cache',
        onOk: async () => {
          if (await onDisable?.(entry.id, '')) setDetailId(null);
        },
      });
      return;
    }
    if (key === 'delete') {
      confirmDanger({
        title: 'Xóa mục cache?',
        content: 'Thao tác này xóa vĩnh viễn bản ghi cache đã chọn.',
        okText: 'Xóa',
        onOk: async () => {
          if (await onDelete?.(entry.id)) setDetailId(null);
        },
      });
    }
  };

  const buildMenuItems = (entry) => {
    const disabled = entry.reviewStatus === 'DISABLED';
    const items = [
      { key: 'view', label: 'Xem chi tiết', icon: <Eye size={15} /> },
    ];
    const approvalLabel = cacheApprovalLabel(entry);
    if (approvalLabel) {
      items.push({ key: 'approve', label: approvalLabel, icon: <CheckCircle2 size={15} /> });
    }
    if (!disabled) {
      items.push({ key: 'correct', label: 'Sửa câu trả lời', icon: <Edit3 size={15} /> });
      items.push({ key: 'disable', label: 'Tắt cache', icon: <PowerOff size={15} />, danger: true });
    }
    items.push({ type: 'divider' });
    items.push({ key: 'delete', label: 'Xóa mục cache', icon: <Trash2 size={15} />, danger: true });
    return items;
  };

  const handleDetailAction = (key) => {
    const entry = detailEntry;
    if (key === 'correct') setDetailId(null);
    handleAction(key, entry);
  };

  const columns = [
    {
      title: 'Câu hỏi',
      key: 'question',
      render: (_, entry) => (
        <div className="answer-cache-question">
          <span className="answer-cache-question__text" title={entry.question}>{entry.question || '—'}</span>
          <span className="answer-cache-question__meta">
            {[entry.mode, entry.classId].filter(Boolean).join(' · ')}
            {!entry.semanticReady && <span className="answer-cache-question__flag">Chưa có embedding</span>}
          </span>
          {!wideTable && <ReviewStatusTags entry={entry} />}
        </div>
      ),
    },
    {
      title: 'Trạng thái',
      key: 'reviewStatus',
      width: 168,
      responsive: ['md'],
      render: (_, entry) => <ReviewStatusTags entry={entry} />,
    },
    {
      title: 'Độ tin cậy',
      key: 'confidence',
      width: 104,
      align: 'right',
      responsive: ['lg'],
      render: (_, entry) => <span className="answer-cache-num">{formatCachePercent(entry.confidence)}</span>,
    },
    {
      title: 'Tái sử dụng',
      key: 'reuse',
      width: 148,
      responsive: ['md'],
      render: (_, entry) => (
        <span className="answer-cache-stack">
          <span className="answer-cache-num">{Number(entry.reuseCount) || 0} lần</span>
          {entry.lastReusedAt && (
            <Text type="secondary" title={formatDateTime(entry.lastReusedAt)}>
              gần nhất {formatCacheShortTime(entry.lastReusedAt)}
            </Text>
          )}
        </span>
      ),
    },
    {
      title: 'Tạo lúc',
      key: 'createdAt',
      width: 116,
      responsive: ['xl'],
      render: (_, entry) => (
        <Text type="secondary" className="answer-cache-num" title={formatDateTime(entry.createdAt)}>
          {formatCacheShortTime(entry.createdAt)}
        </Text>
      ),
    },
    {
      title: '',
      key: 'actions',
      width: 56,
      fixed: wideTable ? 'right' : undefined,
      render: (_, entry) => (
        <EntityActionMenu
          ariaLabel="Thao tác cache"
          disabled={anyMutationRunning}
          items={buildMenuItems(entry)}
          onAction={(key) => handleAction(key, entry)}
        />
      ),
    },
  ];

  const statusOptions = CACHE_STATUS_FILTERS.map(({ value, label }) => ({
    value,
    label: (
      <span className={`answer-cache-filter${value === 'REVIEW_NEEDED' && statusCounts[value] ? ' answer-cache-filter--warn' : ''}`}>
        {label}
        <span className="answer-cache-filter__count">{statusCounts[value]}</span>
      </span>
    ),
  }));

  return (
    <>
      <Card className="answer-cache-table-card" title="Câu trả lời đã lưu">
        <div className="answer-cache-status-filter">
          <Segmented
            aria-label="Lọc theo trạng thái duyệt"
            value={statusFilter}
            onChange={setStatusFilter}
            options={statusOptions}
          />
        </div>
        <SearchableTable
          rowKey="id"
          size="middle"
          tableLayout="fixed"
          // The page scrolls; a second scroll area inside the table cut the last rows off.
          scroll={{ x: wideTable ? 860 : undefined, y: undefined }}
          loading={loading}
          dataSource={visibleEntries}
          columns={columns}
          searchKeys={['question', 'classId', 'id']}
          searchPlaceholder="Tìm theo câu hỏi, mã lớp"
          rowClassName={(entry) => `answer-cache-row${entry.id === detailId ? ' is-open' : ''}`}
          onRow={(entry) => ({
            // The action menu (and its portal) handles its own clicks.
            onClick: (event) => {
              if (!event.target.closest?.('button, a, .ant-dropdown')) setDetailId(entry.id);
            },
            onKeyDown: (event) => {
              if (event.key === 'Enter' && event.target === event.currentTarget) setDetailId(entry.id);
            },
            tabIndex: 0,
          })}
          locale={{
            emptyText: error ? 'Không tải được danh sách cache.'
              : statusFilter ? 'Không có mục nào ở trạng thái này.' : 'Không có mục cache phù hợp.',
          }}
          pagination={{ pageSize: 10, showSizeChanger: true, pageSizeOptions: ['10', '20', '50'] }}
        />
      </Card>

      <Modal
        open={Boolean(detailEntry)}
        title="Chi tiết cache"
        width={920}
        onCancel={() => setDetailId(null)}
        footer={detailEntry && (
          <div className="answer-cache-detail-actions">
            <ActionButton icon={<X size={15} />} onClick={() => setDetailId(null)}>
              Đóng
            </ActionButton>
            <Space wrap>
              {cacheApprovalLabel(detailEntry) && (
                <ActionButton
                  intent="primary"
                  icon={<CheckCircle2 size={15} />}
                  loading={mutationKey === `approve-${detailEntry.id}`}
                  onClick={() => handleDetailAction('approve')}
                >
                  {cacheApprovalLabel(detailEntry)}
                </ActionButton>
              )}
              {detailEntry.reviewStatus !== 'DISABLED' && (
                <>
                  <ActionButton icon={<Edit3 size={15} />} onClick={() => handleDetailAction('correct')}>
                    Sửa câu trả lời
                  </ActionButton>
                  <ActionButton intent="danger" icon={<PowerOff size={15} />} onClick={() => handleDetailAction('disable')}>
                    Tắt cache
                  </ActionButton>
                </>
              )}
              <ActionButton intent="danger" icon={<Trash2 size={15} />} onClick={() => handleDetailAction('delete')}>
                Xóa mục cache
              </ActionButton>
            </Space>
          </div>
        )}
      >
        {detailEntry && (
          <Space orientation="vertical" size="middle" className="answer-cache-detail">
            <div>
              <Text type="secondary">Trạng thái</Text>
              <div><ReviewStatusTags entry={detailEntry} /></div>
            </div>
            {detailEntry.materialChangedAt && (
              <Alert type="warning" showIcon
                title="Học liệu đã thay đổi"
                description={`Hệ thống dừng tái sử dụng mục này từ ${formatDateTime(detailEntry.materialChangedAt)}. Hãy đối chiếu nội dung với giáo trình hiện tại trước khi duyệt lại.`}
              />
            )}
            <div>
              <Text type="secondary">Câu hỏi</Text>
              <Paragraph>{detailEntry.question}</Paragraph>
            </div>
            <CachedAnswerPreview answer={detailEntry.answer} />
            {detailEntry.originalAnswer && (
              <CachedAnswerPreview answer={detailEntry.originalAnswer} original />
            )}
            <Space wrap>
              <Tag>Mode: {detailEntry.mode}</Tag>
              <Tag>Grounding: {detailEntry.groundingType || '—'}</Tag>
              {detailEntry.classId && <Tag>Class: {detailEntry.classId}</Tag>}
              {detailEntry.linkedReviewId && <Tag>Review: {detailEntry.linkedReviewId}</Tag>}
              <Tag>Tái sử dụng: {detailEntry.reuseCount || 0} lần</Tag>
              {Number.isFinite(detailEntry.confidence) && <Tag>Độ tin cậy {formatCachePercent(detailEntry.confidence)}</Tag>}
              <Tag>{detailEntry.semanticReady ? 'Có embedding câu hỏi' : 'Chưa có embedding câu hỏi'}</Tag>
            </Space>
            {detailEntry.createdAt && <Text type="secondary">Tạo lúc {formatDateTime(detailEntry.createdAt)}</Text>}
            {detailEntry.lastReusedAt && (
              <Text type="secondary">Lần dùng cache gần nhất: {formatDateTime(detailEntry.lastReusedAt)}</Text>
            )}
            {detailEntry.expiresAt && (
              <Text type="secondary">Mốc hết hạn lưu trữ: {formatDateTime(detailEntry.expiresAt)}</Text>
            )}
            {(detailEntry.sources?.length > 0) && (
              <div>
                <Text type="secondary">Nguồn tham chiếu</Text>
                <ul className="answer-cache-sources">
                  {detailEntry.sources.map((source) => (
                    <li key={source}>{source}</li>
                  ))}
                </ul>
              </div>
            )}
            {detailEntry.seniorReviewerName && (
              <Text type="secondary">
                Người duyệt: {detailEntry.seniorReviewerName}
                {detailEntry.seniorReviewedAt && ` · ${formatDateTime(detailEntry.seniorReviewedAt)}`}
              </Text>
            )}
            {detailEntry.seniorReviewNotes && (
              <Paragraph type="secondary">Ghi chú: {detailEntry.seniorReviewNotes}</Paragraph>
            )}
          </Space>
        )}
      </Modal>

      <Modal
        open={Boolean(correctEntry)}
        title="Sửa câu trả lời trong cache"
        onCancel={closeCorrectModal}
        footer={(
          <Space>
            <ActionButton onClick={closeCorrectModal}>Hủy</ActionButton>
            <ActionButton
              intent="primary"
              loading={mutationKey === `correct-${correctEntry?.id}`}
              onClick={() => form.submit()}
            >
              Lưu
            </ActionButton>
          </Space>
        )}
      >
        <Form form={form} layout="vertical" onFinish={saveCorrection}>
          <Form.Item
            name="correctedAnswer"
            label="Câu trả lời đã chỉnh"
            rules={[{ required: true, message: 'Nhập câu trả lời đã chỉnh' }]}
          >
            <TextArea rows={8} />
          </Form.Item>
          <Form.Item name="notes" label="Ghi chú Senior">
            <TextArea rows={3} placeholder="Lý do chỉnh sửa (tùy chọn)" />
          </Form.Item>
        </Form>
      </Modal>

    </>
  );
}
