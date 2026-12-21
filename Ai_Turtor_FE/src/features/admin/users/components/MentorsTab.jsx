import { useMemo, useState } from 'react';
import { useQueries, useQuery } from '@tanstack/react-query';
import { BellRing, Inbox, RefreshCw, Trash2, UserCheck, UserX } from 'lucide-react';
import {
  Alert, Card, Collapse, Descriptions, Divider, Drawer, Empty, Segmented, Switch, Table, Tag, Tooltip, Typography, Upload,
} from 'antd';
import ActionButton from '../../../../components/common/ActionButton';
import { CollectionToolbar } from '../../../../components/common/CollectionControls';
import EntityActionMenu from '../../../../components/common/EntityActionMenu';
import MetricStrip from '../../../../components/common/MetricStrip';
import { confirmDanger } from '../../../../components/common/confirmDialog';
import { ACCOUNT_ROLES, getAccountRoleLabel } from '../../../../constants/roles';
import { learningStatisticsApi } from '../../../../services/learningStatisticsApi';
import { STATISTICS_QUERY_ROOT, formatCount } from '../../../learning-statistics/statisticsFormat';
import './MentorsTab.css';

const { Title } = Typography;
const { Dragger } = Upload;

// Same key as the accounts page, so both share one request.
const TEACHER_STATS_KEY = [STATISTICS_QUERY_ROOT, 'teachers', '', ''];
const NO_QUESTION_HINT = 'Số sinh viên trong các lớp của giảng viên này chưa hỏi gia sư AI câu nào ở môn của lớp đó.';

const nameOf = (mentor) => mentor.mentorName || mentor.name || 'Giảng viên';
const emailKey = (value) => String(value || '').trim().toLowerCase();
const specialtiesOf = (mentor) => (Array.isArray(mentor.specializations)
  ? mentor.specializations.join(', ')
  : mentor.specializations || mentor.specialization || '');

/** Students in the teacher's classes, how many of them never asked the AI there, and support requests. */
function classStats(stats) {
  if (!stats) return null;
  const total = Number(stats.totals?.studentCount || 0);
  const asked = Number(stats.totals?.askedStudentCount || 0);
  return {
    classCount: Number(stats.classCount || 0),
    classes: stats.classes || [],
    students: total,
    noQuestion: Math.max(0, total - asked),
    open: Number(stats.escalationOpen || 0),
    assigned: Number(stats.escalationAssigned || 0),
  };
}

function searchText(mentor, role) {
  return [nameOf(mentor), mentor.email, mentor.phone, mentor.mentorCode, specialtiesOf(mentor), getAccountRoleLabel(role)]
    .join(' ').toLowerCase();
}

/** One class of the teacher: its students who never asked the AI in that course. */
function ClassPanel({ query }) {
  if (query.isPending) return <Typography.Text type="secondary">Đang tải...</Typography.Text>;
  if (query.isError) return <Alert type="error" showIcon title="Không tải được danh sách sinh viên của lớp." />;
  const idle = (query.data?.students || []).filter((row) => !Number(row.questionCount));
  if (!idle.length) return <Typography.Text type="secondary">Mọi sinh viên của lớp đã dùng gia sư AI ít nhất một lần.</Typography.Text>;
  return (
    <Table
      size="small"
      rowKey="studentId"
      pagination={idle.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
      dataSource={idle}
      columns={[
        { title: 'MSSV', dataIndex: 'studentCode', width: 110, render: (value) => value || '-' },
        { title: 'Họ tên', dataIndex: 'studentName', render: (value) => value || '-' },
        { title: 'Email', dataIndex: 'email', render: (value) => value || '-' },
      ]}
    />
  );
}

function MentorDrawer({ mentor, stats, role, onClose }) {
  const classes = stats?.classes || [];
  const classQueries = useQueries({
    queries: classes.map((key) => {
      const [courseId, classId] = key.split('/');
      return {
        queryKey: [STATISTICS_QUERY_ROOT, 'course', courseId, classId, '', ''],
        queryFn: ({ signal }) => learningStatisticsApi.course(courseId, { classId }, { signal }),
        enabled: Boolean(mentor),
        staleTime: 60_000,
      };
    }),
  });

  return (
    <Drawer open={Boolean(mentor)} onClose={onClose} size={760} title={mentor ? nameOf(mentor) : ''} destroyOnHidden>
      {mentor && (
        <div className="mentors-drawer">
          <Descriptions
            bordered
            size="small"
            column={1}
            items={[
              { key: 'email', label: 'Email', children: mentor.email || '-' },
              { key: 'role', label: 'Vai trò', children: getAccountRoleLabel(role) },
              { key: 'spec', label: 'Chuyên môn', children: specialtiesOf(mentor) || '-' },
              {
                key: 'active',
                label: 'Nhận yêu cầu hỗ trợ',
                children: mentor.isActive !== false ? <Tag color="green">Đang nhận</Tag> : <Tag>Đã tắt</Tag>,
              },
              {
                key: 'requests',
                label: 'Yêu cầu hỗ trợ được giao',
                children: stats ? `${formatCount(stats.assigned)}, trong đó ${formatCount(stats.open)} đang mở` : '-',
              },
            ]}
          />

          <section>
            <h3>Sinh viên chưa dùng gia sư AI, theo từng lớp</h3>
            <p className="mentors-muted">{NO_QUESTION_HINT}</p>
            {classes.length ? (
              <Collapse
                items={classes.map((key, index) => {
                  const query = classQueries[index];
                  const students = query.data?.students || [];
                  const idle = students.filter((row) => !Number(row.questionCount)).length;
                  return {
                    key,
                    label: (
                      <span className="mentors-class">
                        <strong>{key.replace('/', ' · ')}</strong>
                        <span>
                          {query.data
                            ? `${formatCount(idle)} / ${formatCount(students.length)} sinh viên chưa dùng gia sư AI`
                            : 'Đang tải...'}
                        </span>
                      </span>
                    ),
                    children: <ClassPanel query={query} />,
                  };
                })}
              />
            ) : (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Giảng viên chưa phụ trách lớp nào." />
            )}
          </section>
        </div>
      )}
    </Drawer>
  );
}

export default function MentorsTab({ mentors }) {
  const [search, setSearch] = useState('');
  const [onlyIdle, setOnlyIdle] = useState('all');
  const [openId, setOpenId] = useState('');
  const { list, getRole } = mentors;

  const statsQuery = useQuery({
    queryKey: TEACHER_STATS_KEY,
    queryFn: ({ signal }) => learningStatisticsApi.teachers({}, { signal }),
    staleTime: 60_000,
  });
  const statsByEmail = useMemo(
    () => new Map((statsQuery.data || []).map((row) => [emailKey(row.email), classStats(row)])),
    [statsQuery.data],
  );
  const statsOf = (mentor) => statsByEmail.get(emailKey(mentor.email)) || null;

  const rows = useMemo(() => {
    const needle = search.trim().toLowerCase();
    return list.filter((mentor) => {
      if (onlyIdle === 'idle' && !(statsByEmail.get(emailKey(mentor.email))?.noQuestion > 0)) return false;
      if (onlyIdle === 'off' && mentor.isActive !== false) return false;
      return !needle || searchText(mentor, getRole(mentor)).includes(needle);
    });
  }, [getRole, list, onlyIdle, search, statsByEmail]);

  const activeCount = list.filter((mentor) => mentor.isActive !== false).length;
  const withIdle = list.filter((mentor) => statsOf(mentor)?.noQuestion > 0).length;
  const openRequests = list.reduce((sum, mentor) => sum + (statsOf(mentor)?.open || 0), 0);
  const statsValue = (value) => (statsQuery.isPending ? '…' : formatCount(value));
  const metrics = [
    { key: 'active', label: 'Đang nhận yêu cầu', value: `${formatCount(activeCount)} / ${formatCount(list.length)}`, icon: UserCheck },
    { key: 'idle', label: 'Giảng viên có lớp còn sinh viên chưa dùng gia sư AI', value: statsValue(withIdle), icon: UserX },
    { key: 'open', label: 'Yêu cầu đã giao, chưa xong', value: statsValue(openRequests), icon: BellRing },
  ];

  const statColumn = (title, pick, options = {}) => ({
    title,
    key: title,
    width: options.width || 100,
    align: 'right',
    sorter: (left, right) => (pick(statsOf(left)) ?? -1) - (pick(statsOf(right)) ?? -1),
    render: (_, record) => {
      const stats = statsOf(record);
      if (!stats) return statsQuery.isPending ? '…' : '-';
      return options.render ? options.render(pick(stats), stats) : formatCount(pick(stats));
    },
  });

  const columns = [
    {
      title: 'Giảng viên',
      key: 'name',
      width: 240,
      sorter: (left, right) => nameOf(left).localeCompare(nameOf(right), 'vi'),
      render: (_, record) => (
        <div className="entity-name-cell">
          <strong>{nameOf(record)}</strong>
          {record.email && <span>{record.email}</span>}
        </div>
      ),
    },
    {
      title: 'Chuyên môn',
      key: 'spec',
      ellipsis: true,
      render: (_, record) => specialtiesOf(record) || '-',
    },
    {
      title: 'Vai trò',
      key: 'role',
      width: 130,
      render: (_, record) => {
        const role = getRole(record);
        return <Tag color={role === ACCOUNT_ROLES.SENIOR_MENTOR ? 'purple' : 'geekblue'}>{getAccountRoleLabel(role)}</Tag>;
      },
    },
    statColumn('Lớp phụ trách', (stats) => stats?.classCount, { width: 110 }),
    statColumn('Sinh viên trong lớp', (stats) => stats?.students, { width: 120 }),
    statColumn(
      <Tooltip title={NO_QUESTION_HINT}><span className="mentors-hint">Chưa dùng gia sư AI</span></Tooltip>,
      (stats) => stats?.noQuestion,
      {
        width: 110,
        render: (value) => <span className={value ? 'mentors-idle' : ''}>{formatCount(value)}</span>,
      },
    ),
    statColumn('Đã giao, chưa xong', (stats) => stats?.open, { width: 135 }),
    {
      title: <Tooltip title="Hệ thống chỉ giao yêu cầu hỗ trợ cho giảng viên đang bật."><span className="mentors-hint">Nhận yêu cầu</span></Tooltip>,
      dataIndex: 'isActive',
      key: 'active',
      width: 115,
      render: (value, record) => (
        <span onClick={(event) => event.stopPropagation()}>
          <Switch
            size="small"
            aria-label={`Nhận yêu cầu: ${nameOf(record)}`}
            checked={value !== false}
            onChange={(checked) => mentors.toggle(record.id, 'isActive', checked)}
          />
        </span>
      ),
    },
    {
      title: 'Đã xác minh',
      dataIndex: 'verified',
      key: 'verified',
      width: 105,
      render: (value, record) => (
        <span onClick={(event) => event.stopPropagation()}>
          <Switch
            size="small"
            aria-label={`Đã xác minh: ${nameOf(record)}`}
            checked={Boolean(value)}
            checkedChildren={<UserCheck size={12} />}
            onChange={(checked) => mentors.toggle(record.id, 'verified', checked)}
          />
        </span>
      ),
    },
    {
      title: '',
      key: 'action',
      width: 56,
      render: (_, record) => {
        const nextRole = getRole(record) === ACCOUNT_ROLES.SENIOR_MENTOR ? ACCOUNT_ROLES.TEACHER : ACCOUNT_ROLES.SENIOR_MENTOR;
        return (
          <EntityActionMenu
            disabled={Boolean(mentors.updatingRoleId)}
            items={[
              {
                key: 'role',
                icon: <UserCheck size={14} />,
                label: nextRole === ACCOUNT_ROLES.SENIOR_MENTOR ? 'Nâng lên Senior Mentor' : 'Chuyển về giảng viên',
              },
              { type: 'divider' },
              { key: 'delete', icon: <Trash2 size={14} />, label: 'Xóa khỏi danh sách nhận hỗ trợ', danger: true },
            ]}
            ariaLabel={`Thao tác với ${nameOf(record)}`}
            onAction={(key) => {
              if (key === 'role') mentors.changeRole(record, nextRole);
              if (key === 'delete') {
                confirmDanger({
                  title: 'Xóa giảng viên khỏi danh sách nhận hỗ trợ?',
                  content: 'Giảng viên không còn được giao yêu cầu hỗ trợ. Tài khoản đăng nhập vẫn giữ nguyên. Không thể hoàn tác.',
                  okText: 'Xóa',
                  cancelText: 'Đóng',
                  onOk: () => mentors.remove(record.id),
                });
              }
            }}
          />
        );
      },
    },
  ];

  const openMentor = list.find((mentor) => mentor.id === openId) || null;

  return (
    <Card>
      <MetricStrip ariaLabel="Giảng viên nhận hỗ trợ" items={metrics} />
      {statsQuery.isError && (
        <Alert type="warning" showIcon className="mentors-alert" title="Không tải được số lớp và số sinh viên. Danh sách giảng viên vẫn dùng được." />
      )}
      <CollectionToolbar
        query={search}
        onQueryChange={setSearch}
        filteredCount={rows.length}
        totalCount={list.length}
        placeholder="Tìm theo tên, email hoặc chuyên môn..."
      >
        <ActionButton onClick={() => { mentors.reload(); statsQuery.refetch(); }} icon={<RefreshCw size={14} />}>Làm mới</ActionButton>
      </CollectionToolbar>
      <Segmented
        className="mentors-filter"
        value={onlyIdle}
        onChange={setOnlyIdle}
        aria-label="Lọc giảng viên"
        options={[
          { value: 'all', label: 'Tất cả' },
          { value: 'idle', label: 'Lớp còn sinh viên chưa dùng gia sư AI' },
          { value: 'off', label: 'Đã tắt nhận yêu cầu' },
        ]}
      />
      <Table
        sticky
        scroll={{ x: 1300 }}
        dataSource={rows}
        columns={columns}
        rowKey="id"
        loading={mentors.loading}
        pagination={{ defaultPageSize: 10, showSizeChanger: true, pageSizeOptions: [10, 20, 50] }}
        size="middle"
        rowClassName="mentors-row"
        onRow={(record) => ({ onClick: () => setOpenId(record.id) })}
        locale={{ emptyText: search.trim() || onlyIdle !== 'all' ? 'Không có giảng viên phù hợp bộ lọc.' : 'Chưa có giảng viên.' }}
      />
      <MentorDrawer
        mentor={openMentor}
        stats={openMentor ? statsOf(openMentor) : null}
        role={openMentor ? getRole(openMentor) : ''}
        onClose={() => setOpenId('')}
      />
      <Divider />
      <Title level={5}>Import giảng viên từ Excel</Title>
      <Dragger name="file" multiple={false} beforeUpload={mentors.importFile} accept=".xlsx,.csv" className="mentors-import">
        <p className="ant-upload-drag-icon"><Inbox size={40} style={{ color: '#F37021' }} /></p>
        <p className="ant-upload-text">Kéo tệp Excel vào đây hoặc bấm để chọn</p>
      </Dragger>
      {mentors.importLog && (
        <Alert
          title="Kết quả import"
          description={<pre style={{ margin: 0, whiteSpace: 'pre-wrap' }}>{mentors.importLog}</pre>}
          type="success"
          showIcon
        />
      )}
    </Card>
  );
}
