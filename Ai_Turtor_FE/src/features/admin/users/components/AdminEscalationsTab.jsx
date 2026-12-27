import { useMemo, useState } from 'react';
import { Archive, RefreshCw } from 'lucide-react';
import { Button, Card, Descriptions, Drawer, Segmented, Select, Table, Tooltip } from 'antd';
import ActionButton from '../../../../components/common/ActionButton';
import { CollectionToolbar } from '../../../../components/common/CollectionControls';
import EntityActionMenu from '../../../../components/common/EntityActionMenu';
import StatusLabel from '../../../../components/common/StatusLabel';
import { confirmDanger } from '../../../../components/common/confirmDialog';
import { findPersonById, getPersonDisplayName, getPersonEmail } from '../../../../utils/displayNames';
import { getStatusLabel } from '../../../../utils/statusLabels';
import { formatDateTime } from '../../overview/courseFormat';
import { chatIsOpen, escalationStage, isFinished } from './escalationStatus';
import './AdminEscalationsTab.css';

/** Status groups an admin filters by; the raw status stays on each row. */
const STAGES = [
  { value: 'all', label: 'Tất cả' },
  { value: 'waiting', label: 'Chưa chọn giảng viên' },
  { value: 'chat', label: 'Đang trao đổi' },
  { value: 'done', label: 'Đã xử lý' },
  { value: 'cancelled', label: 'Đã hủy' },
];

const ROUTE_LABELS = {
  CLASS_TEACHER: 'Chuyển cho giảng viên của lớp',
  MENTOR_MATCHING: 'Tìm giảng viên hoặc Senior Mentor phù hợp',
};

const upper = (value) => String(value || '').trim().toUpperCase();

function escalationQuestion(record) {
  return record?.originalQuestion || record?.question || record?.questionPreview || '';
}

const askedAt = (record) => record.questionAskedAt || record.createdAt || record.updatedAt || '';
const timeOf = (record) => new Date(askedAt(record)).getTime() || 0;
const courseLabel = (record) => [record.courseId, record.classId].filter(Boolean).join(' · ');

function studentOf(record, users) {
  const account = findPersonById(users, record.studentId || record.userId);
  const merged = { ...(account || {}), ...record };
  return { name: getPersonDisplayName(merged, 'Sinh viên'), email: getPersonEmail(merged) };
}

function searchText(record, users) {
  const student = studentOf(record, users);
  return [
    student.name,
    student.email,
    record.assignedMentorName,
    record.assignedMentorEmail,
    record.courseId,
    record.classId,
    escalationQuestion(record),
    getStatusLabel(record.status || 'PENDING'),
  ].join(' ').toLowerCase();
}

function askArchive(record, remove) {
  const open = !isFinished(record.status);
  confirmDanger({
    title: open ? 'Hủy và lưu trữ yêu cầu này?' : 'Lưu trữ yêu cầu này?',
    content: open
      ? 'Yêu cầu chưa xong sẽ bị hủy: sinh viên không còn chờ giảng viên trả lời. Yêu cầu cũng ẩn khỏi danh sách này.'
      : 'Yêu cầu ẩn khỏi danh sách này. Câu hỏi và cuộc trò chuyện vẫn được giữ.',
    okText: open ? 'Hủy và lưu trữ' : 'Lưu trữ',
    cancelText: 'Đóng',
    // The row leaves the list once archived, which also closes the drawer.
    onOk: () => remove(record.id),
  });
}

function EscalationDrawer({ record, users, onClose, onArchive }) {
  const student = record ? studentOf(record, users) : null;
  const locked = record ? chatIsOpen(record) : false;
  return (
    <Drawer
      open={Boolean(record)}
      onClose={onClose}
      width={560}
      title="Chi tiết yêu cầu hỗ trợ"
      destroyOnHidden
      footer={record && (
        <div className="admin-escalation-drawer__footer">
          <Tooltip title={locked ? 'Cuộc trò chuyện còn mở. Giảng viên cần đóng nó trước.' : ''}>
            <Button danger icon={<Archive size={14} />} disabled={locked} onClick={() => onArchive(record)}>
              {isFinished(record.status) ? 'Lưu trữ' : 'Hủy và lưu trữ'}
            </Button>
          </Tooltip>
        </div>
      )}
    >
      {record && (
        <div className="admin-escalation-drawer">
          <Descriptions column={1} size="small" bordered>
            <Descriptions.Item label="Sinh viên">
              <strong>{student.name}</strong>
              {student.email && <div className="admin-escalation-muted">{student.email}</div>}
            </Descriptions.Item>
            <Descriptions.Item label="Môn · lớp">{courseLabel(record) || '—'}</Descriptions.Item>
            <Descriptions.Item label="Gửi lúc">{formatDateTime(askedAt(record))}</Descriptions.Item>
            <Descriptions.Item label="Trạng thái"><StatusLabel status={record.status || 'PENDING'} /></Descriptions.Item>
            <Descriptions.Item label="Hướng xử lý">{ROUTE_LABELS[upper(record.escalationRoute)] || '—'}</Descriptions.Item>
            <Descriptions.Item label="Giảng viên được giao">
              {record.assignedMentorName || record.assignedMentorEmail ? (
                <>
                  <strong>{record.assignedMentorName || record.assignedMentorEmail}</strong>
                  {record.mentorAssignedAt && (
                    <div className="admin-escalation-muted">Giao lúc {formatDateTime(record.mentorAssignedAt)}</div>
                  )}
                </>
              ) : 'Chưa giao'}
            </Descriptions.Item>
            {record.userSatisfactionRating != null && (
              <Descriptions.Item label="Sinh viên đánh giá">
                {record.userSatisfactionRating}/5{record.userFeedback ? ` · ${record.userFeedback}` : ''}
              </Descriptions.Item>
            )}
            {record.cancelReason && (
              <Descriptions.Item label="Lý do hủy">
                {record.cancelReason === 'ADMIN_ARCHIVED' ? 'Quản trị viên lưu trữ' : record.cancelReason}
              </Descriptions.Item>
            )}
          </Descriptions>

          <section>
            <h3>Câu hỏi của sinh viên</h3>
            <p className="admin-escalation-text">{escalationQuestion(record) || '—'}</p>
          </section>
          {record.aiResponse && (
            <section>
              <h3>Câu trả lời của AI trước khi gửi giảng viên</h3>
              <p className="admin-escalation-text admin-escalation-text--ai">{record.aiResponse}</p>
            </section>
          )}
        </div>
      )}
    </Drawer>
  );
}

export default function AdminEscalationsTab({ escalations, users, initialStage }) {
  const [search, setSearch] = useState('');
  const [stage, setStage] = useState(STAGES.some((item) => item.value === initialStage) ? initialStage : 'all');
  const [course, setCourse] = useState('');
  const [openId, setOpenId] = useState('');

  const list = escalations.list;
  const courseOptions = useMemo(() => {
    const ids = [...new Set(list.map((item) => item.courseId).filter(Boolean))].sort();
    return [{ value: '', label: 'Tất cả môn' }, ...ids.map((id) => ({ value: id, label: id }))];
  }, [list]);

  const inCourse = useMemo(
    () => (course ? list.filter((item) => item.courseId === course) : list),
    [list, course],
  );
  const stageCounts = useMemo(() => inCourse.reduce((counts, item) => {
    const key = escalationStage(item.status);
    return { ...counts, [key]: (counts[key] || 0) + 1 };
  }, { all: inCourse.length }), [inCourse]);

  const rows = useMemo(() => {
    const needle = search.trim().toLowerCase();
    return inCourse.filter((item) => (stage === 'all' || escalationStage(item.status) === stage)
      && (!needle || searchText(item, users).includes(needle)));
  }, [inCourse, stage, search, users]);

  const openRecord = list.find((item) => item.id === openId) || null;
  const archive = (record) => askArchive(record, escalations.remove);

  const columns = [
    {
      title: 'Sinh viên',
      key: 'student',
      width: 220,
      render: (_, record) => {
        const student = studentOf(record, users);
        return (
          <div className="entity-name-cell">
            <strong>{student.name}</strong>
            {student.email && <span>{student.email}</span>}
          </div>
        );
      },
    },
    {
      title: 'Câu hỏi',
      key: 'question',
      render: (_, record) => (
        <div className="admin-escalation-question">
          <span title={escalationQuestion(record)}>{escalationQuestion(record) || '—'}</span>
          {courseLabel(record) && <small>{courseLabel(record)}</small>}
        </div>
      ),
    },
    {
      title: 'Giảng viên được giao',
      key: 'mentor',
      width: 190,
      render: (_, record) => record.assignedMentorName || record.assignedMentorEmail
        || <span className="admin-escalation-muted">Chưa giao</span>,
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      width: 220,
      render: (value) => <StatusLabel status={value || 'PENDING'} className="admin-escalation-status" />,
    },
    {
      title: 'Gửi lúc',
      key: 'askedAt',
      width: 150,
      sorter: (left, right) => timeOf(left) - timeOf(right),
      defaultSortOrder: 'descend',
      render: (_, record) => formatDateTime(askedAt(record)),
    },
    {
      title: '',
      key: 'action',
      width: 50,
      render: (_, record) => (
        <EntityActionMenu
          items={[{
            key: 'archive',
            icon: <Archive size={14} />,
            label: isFinished(record.status) ? 'Lưu trữ' : 'Hủy và lưu trữ',
            danger: true,
            disabled: chatIsOpen(record),
          }]}
          ariaLabel="Thao tác yêu cầu hỗ trợ"
          onAction={() => archive(record)}
        />
      ),
    },
  ];

  return (
    <Card>
      <CollectionToolbar
        query={search}
        onQueryChange={setSearch}
        filteredCount={rows.length}
        totalCount={list.length}
        placeholder="Tìm sinh viên, giảng viên, môn hoặc câu hỏi..."
      >
        <ActionButton onClick={escalations.reload} icon={<RefreshCw size={14} />}>Làm mới</ActionButton>
      </CollectionToolbar>
      <div className="admin-escalation-filters">
        <Segmented
          value={stage}
          onChange={setStage}
          options={STAGES.map((item) => ({
            value: item.value,
            label: `${item.label} ${(stageCounts[item.value] || 0).toLocaleString('vi-VN')}`,
          }))}
          aria-label="Lọc theo trạng thái"
        />
        <Select
          value={course}
          onChange={setCourse}
          options={courseOptions}
          showSearch
          className="admin-escalation-course"
          aria-label="Lọc theo môn"
        />
      </div>
      <Table
        dataSource={rows}
        columns={columns}
        rowKey="id"
        loading={escalations.loading}
        pagination={{ defaultPageSize: 10, showSizeChanger: true, pageSizeOptions: [10, 20, 50] }}
        size="middle"
        sticky
        scroll={{ x: 960 }}
        rowClassName="admin-escalation-row"
        onRow={(record) => ({ onClick: () => setOpenId(record.id) })}
        locale={{ emptyText: search.trim() || stage !== 'all' || course ? 'Không có yêu cầu phù hợp bộ lọc.' : 'Không có yêu cầu hỗ trợ.' }}
      />
      <EscalationDrawer record={openRecord} users={users} onClose={() => setOpenId('')} onArchive={archive} />
    </Card>
  );
}
