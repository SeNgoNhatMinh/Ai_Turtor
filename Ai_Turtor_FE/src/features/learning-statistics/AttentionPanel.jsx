import { useState } from 'react';
import {
  Alert, Button, Input, Segmented, Space, Table, Tag, Tooltip,
} from 'antd';
import { Eye } from 'lucide-react';
import {
  ATTENTION_REASONS, fold, reasonText,
} from './practiceStatistics';
import { byNumber, byText, formatCount, formatDateTime } from './statisticsFormat';

/**
 * "Sinh viên cần chú ý": students the system thinks need a look, each with every reason.
 * A row opens the student's statistics per course.
 */
export default function AttentionPanel({ query, onOpenStudent }) {
  const [type, setType] = useState('ALL');
  const [keyword, setKeyword] = useState('');
  const data = query.data;
  const all = data?.students || [];
  const rows = all.filter((row) => (type === 'ALL' || row.reasons.some((reason) => reason.type === type))
    && (!keyword || [row.studentCode, row.studentName, row.email].some((value) => fold(value).includes(fold(keyword)))));

  const columns = [
    { title: 'Mã SV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: (value) => value || '-' },
    {
      title: 'Họ tên',
      key: 'name',
      width: 240,
      sorter: byText((row) => row.studentName),
      render: (_, row) => (
        <div className="entity-name-cell">
          <strong>{row.studentName || row.studentId}</strong>
          {row.email && <span>{row.email}</span>}
        </div>
      ),
    },
    {
      title: 'Lý do',
      key: 'reasons',
      sorter: byNumber((row) => row.reasons.length),
      render: (_, row) => (
        <Space size={[4, 4]} wrap>
          {row.reasons.map((reason) => (
            <Tooltip key={`${reason.type}-${reason.courseId || ''}`} title={ATTENTION_REASONS[reason.type]?.rule(data)}>
              <Tag color={ATTENTION_REASONS[reason.type]?.color}>
                <strong>{ATTENTION_REASONS[reason.type]?.label || reason.type}</strong>
                {' · '}
                {reasonText(reason)}
              </Tag>
            </Tooltip>
          ))}
        </Space>
      ),
    },
    {
      title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: formatDateTime,
    },
    {
      title: '', key: 'actions', width: 60, fixed: 'right',
      render: (_, row) => (
        <Tooltip title="Xem theo từng môn">
          <Button
            size="small"
            aria-label={`Xem ${row.studentName || row.studentCode || 'sinh viên'} theo từng môn`}
            icon={<Eye size={14} />}
            onClick={() => onOpenStudent(row.studentId)}
          />
        </Tooltip>
      ),
    },
  ];

  if (query.error && !data) {
    return <Alert type="error" showIcon title="Không tải được danh sách sinh viên cần chú ý. Bấm Làm mới để thử lại." />;
  }
  const count = (key) => (key === 'ALL' ? all.length : data?.counts?.[key] || 0);
  return (
    <Space orientation="vertical" size={12} style={{ width: '100%' }}>
      <p className="insight-note" style={{ margin: 0 }}>
        Sinh viên mà hệ thống thấy cần giảng viên hoặc phòng đào tạo để ý. Mỗi sinh viên chỉ có một dòng, kèm mọi lý do.
        Rê chuột vào một lý do để xem cách tính. Sinh viên chưa dùng gia sư AI lần nào xem ở trang Giảng viên nhận hỗ trợ.
      </p>
      <Space wrap>
        <Segmented
          value={type}
          onChange={setType}
          aria-label="Lọc theo lý do"
          options={['ALL', ...Object.keys(ATTENTION_REASONS)].map((key) => ({
            value: key,
            label: `${key === 'ALL' ? 'Tất cả' : ATTENTION_REASONS[key].label} (${formatCount(count(key))})`,
          }))}
        />
        <Input.Search
          allowClear
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          placeholder="Tìm mã SV, họ tên, email"
          aria-label="Tìm sinh viên cần chú ý"
          style={{ width: 280 }}
        />
      </Space>
      {type !== 'ALL' && <p className="insight-note" style={{ margin: 0 }}>{ATTENTION_REASONS[type].rule(data)}</p>}
      <Table
        rowKey="studentId"
        size="small"
        loading={query.isFetching}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
        scroll={{ x: 1000 }}
        locale={{ emptyText: query.isPending ? 'Đang tải...' : 'Không có sinh viên nào cần chú ý theo bộ lọc này.' }}
        onRow={(row) => ({ onDoubleClick: () => onOpenStudent(row.studentId) })}
      />
    </Space>
  );
}
