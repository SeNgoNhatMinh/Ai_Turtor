import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useSearchParams } from 'react-router-dom';
import { Alert, Button, Card, Input, Segmented, Switch, Table, Tag, Tooltip, Typography } from 'antd';
import { RefreshCw, Search } from 'lucide-react';
import PageHeader from '../../../components/common/PageHeader';
import { adminAiLogsApi } from '../../../services/adminAiLogsApi';
import TraceId from './TraceId';
import TraceDetailDrawer from './TraceDetailDrawer';
import {
  MAIN_WORKERS,
  STATUS_FILTERS,
  formatClock,
  formatDay,
  formatDuration,
  traceStatus,
  workerLabel,
} from './traceFormat';
import './AdminAiTracesPage.css';

const { Text } = Typography;
const PAGE_SIZE = 20;

function WorkerDots({ workers = {} }) {
  return (
    <span className="trace-workers">
      {MAIN_WORKERS.map((workerId) => {
        const status = workers[workerId];
        const meta = status ? traceStatus(status) : { label: 'Không chạy', color: 'none' };
        const label = workerLabel(workerId);
        return (
          <Tooltip key={workerId} title={`${label.name}: ${meta.label}`}>
            <span className={`trace-workers__dot trace-workers__dot--${meta.color}`} aria-label={`${label.name}: ${meta.label}`}>
              {label.short}
            </span>
          </Tooltip>
        );
      })}
    </span>
  );
}

const COLUMNS = [
  {
    title: 'Bắt đầu',
    dataIndex: 'startedAt',
    width: 112,
    responsive: ['sm'],
    render: (value) => (
      <span className="trace-time">
        <span className="trace-num">{formatClock(value)}</span>
        <Text type="secondary">{formatDay(value)}</Text>
      </span>
    ),
  },
  { title: 'Trace ID', dataIndex: 'traceId', width: 180, render: (value) => <TraceId value={value} /> },
  {
    title: 'Sinh viên',
    key: 'student',
    width: 180,
    ellipsis: true,
    responsive: ['md'],
    render: (_, row) => (row.studentCode || row.studentName ? (
      <span className="trace-student">
        <span>{row.studentCode || '—'}</span>
        {row.studentName && <Text type="secondary" ellipsis>{row.studentName}</Text>}
      </span>
    ) : <Text type="secondary">—</Text>),
  },
  {
    title: 'Môn / route',
    key: 'scope',
    width: 170,
    responsive: ['lg'],
    render: (_, row) => (
      <span className="trace-student">
        <span>{[row.courseId, row.classId].filter(Boolean).join(' / ') || '—'}</span>
        {row.mode && <Text type="secondary">{[row.mode, row.subIntent].filter(Boolean).join(' · ')}</Text>}
      </span>
    ),
  },
  { title: 'Worker', dataIndex: 'workers', width: 120, responsive: ['md'], render: (value) => <WorkerDots workers={value} /> },
  {
    title: 'Thời gian',
    dataIndex: 'durationMs',
    width: 96,
    responsive: ['sm'],
    align: 'right',
    render: (value) => <span className="trace-num">{formatDuration(value)}</span>,
  },
  {
    title: 'Trạng thái',
    dataIndex: 'status',
    width: 150,
    render: (value) => {
      const meta = traceStatus(value);
      return <Tag color={meta.color}>{meta.label}</Tag>;
    },
  },
];

const STATUS_VALUES = new Set(STATUS_FILTERS.map((option) => option.value).filter(Boolean));

export default function AdminAiTracesPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  // The status filter lives in the URL, so the dashboard can link straight to "Lỗi" or "Timeout".
  const urlStatus = String(searchParams.get('status') || '').toUpperCase();
  const status = STATUS_VALUES.has(urlStatus) ? urlStatus : '';
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);
  const [live, setLive] = useState(true);
  const openTraceId = searchParams.get('trace') || '';

  const listQuery = useQuery({
    queryKey: ['admin', 'ai-traces', { status, query, page }],
    queryFn: ({ signal }) => adminAiLogsApi.getTraceRequests({
      status, q: query, page: page - 1, size: PAGE_SIZE,
    }, { signal }),
    placeholderData: keepPreviousData,
    refetchInterval: live ? 10_000 : false,
    refetchIntervalInBackground: false,
  });
  const data = listQuery.data;
  const counts = data?.statusCounts || {};
  const totalAll = Object.values(counts).reduce((sum, value) => sum + Number(value || 0), 0);

  const openTrace = (traceId) => {
    const next = new URLSearchParams(searchParams);
    if (traceId) next.set('trace', traceId); else next.delete('trace');
    setSearchParams(next, { replace: !traceId });
  };

  const changeStatus = (value) => {
    const next = new URLSearchParams(searchParams);
    if (value) next.set('status', value); else next.delete('status');
    setSearchParams(next, { replace: true });
    setPage(1);
  };

  const search = (value) => {
    const text = String(value || '').trim();
    setQuery(text);
    setPage(1);
    // A full trace ID pasted into search goes straight to its detail.
    if (/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(text)) openTrace(text.toLowerCase());
  };

  const filterOptions = STATUS_FILTERS.map((option) => {
    const count = option.value ? Number(counts[option.value] || 0) : totalAll;
    return {
      value: option.value,
      label: (
        <span className="trace-filter">
          {option.label}
          <span className="trace-filter__count trace-num">{data ? count.toLocaleString('vi-VN') : '—'}</span>
        </span>
      ),
    };
  });

  return (
    <div className="portal-section admin-route-page admin-ai-traces-page">
      <PageHeader
        eyebrow="Giám sát AI"
        title="Truy vết yêu cầu AI"
        description="Mỗi dòng là một câu hỏi của sinh viên đi qua pipeline AI. Bấm vào dòng để xem từng worker chạy bao lâu, bước nào lỗi và output đã sinh."
      />

      <Card className="admin-ai-traces-card">
        <div className="admin-ai-traces-toolbar">
          <Segmented
            value={status}
            onChange={changeStatus}
            options={filterOptions}
            className="admin-ai-traces-filters"
          />
          <div className="admin-ai-traces-actions">
            <Input
              allowClear
              prefix={<Search size={15} aria-hidden />}
              placeholder="Dán trace ID (đủ hoặc 8 ký tự đầu)"
              onPressEnter={(event) => search(event.currentTarget.value)}
              onClear={() => search('')}
              className="admin-ai-traces-search"
              aria-label="Tìm theo trace ID, nhấn Enter để tìm"
            />
            <label className="admin-ai-traces-live">
              <Switch size="small" checked={live} onChange={setLive} aria-label="Tự làm mới" />
              <span>Tự làm mới</span>
            </label>
            <Button
              icon={<RefreshCw size={15} />}
              onClick={() => listQuery.refetch()}
              loading={listQuery.isFetching && !listQuery.isPending}
            >
              Làm mới
            </Button>
          </div>
        </div>

        {listQuery.isError && (
          <Alert
            type="error"
            showIcon
            className="admin-ai-traces-alert"
            message="Không tải được danh sách trace"
            description={listQuery.error?.message || 'Kiểm tra backend đã deploy endpoint /api/admin/ai-worker-traces/requests.'}
          />
        )}

        <Table
          rowKey="traceId"
          size="middle"
          columns={COLUMNS}
          dataSource={data?.items || []}
          loading={listQuery.isPending}
          scroll={{ x: 'max-content' }}
          rowClassName={(row) => `admin-ai-traces-row${row.traceId === openTraceId ? ' is-open' : ''}`}
          onRow={(row) => ({
            // Copying a trace ID must not also open the drawer.
            onClick: (event) => {
              if (!event.target.closest?.('.ant-typography-copy')) openTrace(row.traceId);
            },
            onKeyDown: (event) => { if (event.key === 'Enter') openTrace(row.traceId); },
            tabIndex: 0,
          })}
          locale={{ emptyText: query ? 'Không có trace nào khớp' : 'Chưa có trace nào' }}
          pagination={{
            current: page,
            pageSize: PAGE_SIZE,
            total: data?.total || 0,
            showSizeChanger: false,
            onChange: setPage,
            showTotal: (total) => `${total.toLocaleString('vi-VN')} yêu cầu`,
          }}
        />
      </Card>

      <TraceDetailDrawer traceId={openTraceId} onClose={() => openTrace('')} />
    </div>
  );
}
