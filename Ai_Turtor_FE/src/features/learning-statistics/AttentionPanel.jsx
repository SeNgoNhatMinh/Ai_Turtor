import { useState } from 'react';
import {
  Alert, Button, Input, Segmented, Select, Space, Table, Tag, Tooltip,
} from 'antd';
import { Eye, MessageSquare } from 'lucide-react';
import MessageStudentModal from './MessageStudentModal';
import { findSent, sentText, useOutreach } from './outreach';
import {
  ATTENTION_REASONS, fold, reasonText, studentsToLookAt,
} from './practiceStatistics';
import { byNumber, byText, formatCount, formatDateTime } from './statisticsFormat';
import './InsightsOverview.css';

/**
 * "Sinh viên cần chú ý": students the system thinks need a look, each with every reason.
 * "Đã học" (the first filter) leaves out students who never used the AI tutor; they have their own filter.
 * A row opens the student's statistics per course.
 */
export default function AttentionPanel({ query, onOpenStudent, initialReason }) {
  const [type, setType] = useState(ATTENTION_REASONS[initialReason] ? initialReason : 'ALL');
  const [keyword, setKeyword] = useState('');
  const [className, setClassName] = useState('');
  const [messaging, setMessaging] = useState(null);
  const outreach = useOutreach();
  const data = query.data;
  const all = data?.students || [];
  const learned = studentsToLookAt(all);
  const classOptions = [...new Set(all.flatMap((row) => row.classes || []))].sort();
  const rows = (type === 'ALL' ? learned : all.filter((row) => row.reasons.some((reason) => reason.type === type))).filter((row) => (
    !className || (row.classes || []).includes(className))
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
      title: 'Lớp',
      key: 'classes',
      width: 190,
      sorter: byText((row) => row.classes?.[0]),
      render: (_, row) => (row.classes?.length ? row.classes.join(', ') : 'Chưa xếp lớp'),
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
                {reasonText(reason) && ` · ${reasonText(reason)}`}
              </Tag>
            </Tooltip>
          ))}
        </Space>
      ),
    },
    {
      title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: (value) => (value ? formatDateTime(value) : 'Chưa có'),
    },
    {
      title: '', key: 'actions', width: 170, fixed: 'right',
      render: (_, row) => {
        const name = row.studentName || row.studentCode || 'sinh viên';
        const last = findSent(outreach.data?.messages, row.studentId);
        return (
          <>
            <Button size="small" className="outreach-button" aria-label={`Nhắn ${name}`} icon={<MessageSquare size={14} />} onClick={() => setMessaging(row)}>Nhắn</Button>
            <Tooltip title="Xem theo từng môn">
              <Button
                size="small"
                aria-label={`Xem ${name} theo từng môn`}
                icon={<Eye size={14} />}
                onClick={() => onOpenStudent(row.studentId)}
              />
            </Tooltip>
            {last && <small className="outreach-note">Đã nhắn {sentText(last)}</small>}
          </>
        );
      },
    },
  ];

  if (query.error && !data) {
    return <Alert type="error" showIcon title="Không tải được danh sách sinh viên cần chú ý. Bấm Làm mới để thử lại." />;
  }
  const count = (key) => (key === 'ALL' ? learned.length : data?.counts?.[key] || 0);
  return (
    <Space orientation="vertical" size={12} style={{ width: '100%' }}>
      <p className="insight-note" style={{ margin: 0 }}>
        Sinh viên mà hệ thống thấy cần giảng viên hoặc phòng đào tạo để ý. Mỗi sinh viên chỉ có một dòng, kèm mọi lý do.
        Rê chuột vào một lý do để xem cách tính. Sinh viên có ghi danh nhưng chưa dùng gia sư AI lần nào nằm riêng ở mục Chưa dùng AI.
      </p>
      <Space wrap>
        <Segmented
          value={type}
          onChange={setType}
          aria-label="Lọc theo lý do"
          options={['ALL', ...Object.keys(ATTENTION_REASONS)].map((key) => ({
            value: key,
            label: `${key === 'ALL' ? 'Đã học' : ATTENTION_REASONS[key].label} (${formatCount(count(key))})`,
          }))}
        />
        <Select
          allowClear
          showSearch
          value={className || undefined}
          onChange={(value) => setClassName(value || '')}
          placeholder="Tất cả lớp"
          aria-label="Lọc theo lớp"
          options={classOptions.map((value) => ({ value, label: value }))}
          style={{ width: 180 }}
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
        scroll={{ x: 1300 }}
        locale={{ emptyText: query.isPending ? 'Đang tải...' : 'Không có sinh viên nào cần chú ý theo bộ lọc này.' }}
        onRow={(row) => ({ onDoubleClick: () => onOpenStudent(row.studentId) })}
      />
      {messaging && <MessageStudentModal student={messaging} onClose={() => setMessaging(null)} />}
    </Space>
  );
}
