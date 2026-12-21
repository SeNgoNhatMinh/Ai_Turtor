import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import {
  Alert, Button, DatePicker, Input, Select, Table, Tag, message,
} from 'antd';
import { Download } from 'lucide-react';
import PageHeader from '../../../components/common/PageHeader';
import { getUserFacingError } from '../../../services/apiClient';
import { auditLogsApi } from '../../../services/adminManagementApi';
import { downloadCsv } from '../../learning-statistics/statisticsFormat';
import { formatDateTime } from '../overview/courseFormat';
import { AUDIT_ACTIONS, AUDIT_TARGETS, toLocalDate } from './managementFormat';
import './AdminManagement.css';

const PAGE_SIZE = 50;
const EXPORT_LIMIT = 2000;

const actorText = (row) => row.actorName || row.actorEmail || row.actorId;
const resultText = (row) => (row.success ? 'Thành công' : `Lỗi ${row.statusCode}`);
const targetText = (row) => [row.targetName, row.targetId].filter(Boolean).join(' · ');

/** "Nhật ký thao tác": every change an admin made (create, edit, delete), newest first. Read only. */
export default function AuditLogPage() {
  const [range, setRange] = useState(null);
  const [actorId, setActorId] = useState('');
  const [targetType, setTargetType] = useState('');
  const [action, setAction] = useState('');
  const [success, setSuccess] = useState('');
  const [keyword, setKeyword] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(1);
  const [exporting, setExporting] = useState(false);

  const filter = {
    from: toLocalDate(range?.[0]),
    to: toLocalDate(range?.[1]),
    actorId,
    targetType,
    action,
    success,
    q,
  };
  const actors = useQuery({ queryKey: ['admin', 'audit-logs', 'actors'], queryFn: ({ signal }) => auditLogsApi.actors({ signal }) });
  const logs = useQuery({
    queryKey: ['admin', 'audit-logs', filter, page],
    queryFn: ({ signal }) => auditLogsApi.search({ ...filter, page: page - 1, size: PAGE_SIZE }, { signal }),
    placeholderData: keepPreviousData,
  });
  const change = (setter) => (value) => {
    setter(value ?? '');
    setPage(1);
  };

  const exportCsv = async () => {
    setExporting(true);
    try {
      const data = await auditLogsApi.search({ ...filter, page: 0, size: EXPORT_LIMIT });
      downloadCsv('nhat-ky-thao-tac.csv', [
        { title: 'Thời gian', value: (row) => formatDateTime(row.at) },
        { title: 'Người làm', value: actorText },
        { title: 'Email', value: (row) => row.actorEmail },
        { title: 'Thao tác', value: (row) => row.label },
        { title: 'Loại', value: (row) => AUDIT_ACTIONS[row.action]?.label || row.action },
        { title: 'Đối tượng', value: (row) => AUDIT_TARGETS[row.targetType] || row.targetType },
        { title: 'Chi tiết đối tượng', value: targetText },
        { title: 'Kết quả', value: resultText },
        { title: 'Đường dẫn', value: (row) => `${row.method} ${row.path}${row.query ? `?${row.query}` : ''}` },
      ], data.items || []);
      if (data.total > EXPORT_LIMIT) message.info(`Đã xuất ${EXPORT_LIMIT} dòng mới nhất trên ${data.total}. Hãy thu hẹp khoảng ngày để xuất phần còn lại.`);
    } catch (error) {
      message.error(getUserFacingError(error, 'Không xuất được nhật ký.'));
    } finally {
      setExporting(false);
    }
  };

  return (
    <div className="portal-section admin-route-page admin-mgmt">
      <PageHeader
        eyebrow="Hệ thống"
        title="Nhật ký thao tác"
        description="Mọi thao tác tạo, sửa, xóa của quản trị viên: ai làm, làm gì, với đối tượng nào, lúc nào và kết quả. Chỉ để xem."
        actions={<Button icon={<Download size={14} />} loading={exporting} onClick={exportCsv}>Xuất CSV</Button>}
      />
      <div className="admin-mgmt__toolbar">
        <DatePicker.RangePicker
          format="DD/MM/YYYY"
          value={range}
          onChange={change(setRange)}
          aria-label="Khoảng ngày"
          placeholder={['Từ ngày', 'Đến ngày']}
        />
        <Select
          allowClear
          showSearch
          optionFilterProp="label"
          placeholder="Người làm"
          aria-label="Lọc theo người làm"
          style={{ width: 220 }}
          value={actorId || undefined}
          onChange={change(setActorId)}
          loading={actors.isPending}
          options={(actors.data || []).map((row) => ({ value: row.actorId, label: `${actorText(row)} (${row.count})` }))}
        />
        <Select
          allowClear
          placeholder="Đối tượng"
          aria-label="Lọc theo đối tượng"
          style={{ width: 190 }}
          value={targetType || undefined}
          onChange={change(setTargetType)}
          options={Object.entries(AUDIT_TARGETS).map(([value, label]) => ({ value, label }))}
        />
        <Select
          allowClear
          placeholder="Loại thao tác"
          aria-label="Lọc theo loại thao tác"
          style={{ width: 150 }}
          value={action || undefined}
          onChange={change(setAction)}
          options={Object.entries(AUDIT_ACTIONS).map(([value, item]) => ({ value, label: item.label }))}
        />
        <Select
          allowClear
          placeholder="Kết quả"
          aria-label="Lọc theo kết quả"
          style={{ width: 140 }}
          value={success || undefined}
          onChange={change(setSuccess)}
          options={[{ value: 'true', label: 'Thành công' }, { value: 'false', label: 'Thất bại' }]}
        />
        <Input.Search
          allowClear
          placeholder="Tìm thao tác, người, mã đối tượng"
          aria-label="Tìm trong nhật ký"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            if (!event.target.value) change(setQ)('');
          }}
          onSearch={(value) => change(setQ)(value.trim())}
        />
      </div>
      {logs.error && <Alert type="error" showIcon title={getUserFacingError(logs.error, 'Không tải được nhật ký.')} />}
      <Table
        rowKey="id"
        size="small"
        loading={logs.isFetching}
        dataSource={logs.data?.items || []}
        locale={{ emptyText: 'Chưa có thao tác nào phù hợp.' }}
        pagination={{
          current: page,
          pageSize: PAGE_SIZE,
          total: logs.data?.total || 0,
          showSizeChanger: false,
          showTotal: (total) => `${total} thao tác`,
          onChange: setPage,
        }}
        expandable={{
          expandedRowRender: (row) => (
            <code>{row.method} {row.path}{row.query ? `?${row.query}` : ''}</code>
          ),
        }}
        columns={[
          { title: 'Thời gian', dataIndex: 'at', width: 160, render: formatDateTime },
          {
            title: 'Người làm', key: 'actor', width: 220,
            render: (_, row) => (
              <div className="admin-mgmt__name">
                <strong>{actorText(row)}</strong>
                {row.actorEmail && row.actorName && <small>{row.actorEmail}</small>}
              </div>
            ),
          },
          {
            title: 'Thao tác', key: 'label',
            render: (_, row) => (
              <span>
                <Tag color={AUDIT_ACTIONS[row.action]?.color}>{AUDIT_ACTIONS[row.action]?.label || row.action}</Tag>
                {row.label}
              </span>
            ),
          },
          {
            title: 'Đối tượng', key: 'target', width: 280,
            render: (_, row) => (
              <div className="admin-mgmt__name">
                <span>{AUDIT_TARGETS[row.targetType] || row.targetType}</span>
                <small>{targetText(row) || '-'}</small>
              </div>
            ),
          },
          {
            title: 'Kết quả', key: 'result', width: 120,
            render: (_, row) => <Tag color={row.success ? 'green' : 'red'}>{resultText(row)}</Tag>,
          },
        ]}
      />
    </div>
  );
}
