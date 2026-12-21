import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Card, Input, Select, Space, Switch, Table, Tag, Tooltip, message,
} from 'antd';
import {
  AlertTriangle, GraduationCap, LayoutGrid, UserX, Users,
} from 'lucide-react';
import MetricStrip from '../../../components/common/MetricStrip';
import PageHeader from '../../../components/common/PageHeader';
import { getUserFacingError } from '../../../services/apiClient';
import { assignClassTeacher, semestersApi, teachingLoadApi } from '../../../services/adminManagementApi';
import { formatCount } from '../../learning-statistics/statisticsFormat';
import { TEACHING_PROBLEMS, matches } from './managementFormat';
import { SEMESTERS_KEY, TEACHING_LOAD_KEY } from './managementQueries';
import './AdminManagement.css';

const NO_SEMESTER = 'NONE';
const classKey = (row) => `${row.courseId}/${row.classId}`;

function AssignTeacher({ row, teachers, onAssigned }) {
  const [teacherId, setTeacherId] = useState();
  const [busy, setBusy] = useState(false);
  const assign = async () => {
    const teacher = teachers.find((item) => item.teacherId === teacherId);
    if (!teacher) return;
    setBusy(true);
    try {
      await assignClassTeacher(row.courseId, row.classId, teacher);
      message.success(`Đã giao lớp ${row.classId} cho ${teacher.name || teacher.email}.`);
      await onAssigned();
    } catch (error) {
      message.error(getUserFacingError(error, 'Không gán được giảng viên.'));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Space.Compact style={{ width: '100%' }}>
      <Select
        showSearch
        optionFilterProp="label"
        placeholder="Chọn giảng viên"
        aria-label={`Chọn giảng viên cho lớp ${row.classId} môn ${row.courseId}`}
        style={{ minWidth: 200, flex: 1 }}
        value={teacherId}
        onChange={setTeacherId}
        options={teachers.map((teacher) => ({
          value: teacher.teacherId,
          label: `${teacher.name || teacher.email} (${teacher.classCount} lớp)`,
        }))}
      />
      <Button type="primary" disabled={!teacherId} loading={busy} onClick={assign}>Gán</Button>
    </Space.Compact>
  );
}

/** "Phân công giảng viên": classes and students per teacher, and classes that need a teacher. */
export default function TeachingLoadPage() {
  const queryClient = useQueryClient();
  const [semester, setSemester] = useState('');
  const [includeClosed, setIncludeClosed] = useState(false);
  const [keyword, setKeyword] = useState('');
  const [onlyIdle, setOnlyIdle] = useState(false);
  const semesters = useQuery({ queryKey: SEMESTERS_KEY, queryFn: ({ signal }) => semestersApi.list({ signal }) });
  const load = useQuery({
    queryKey: [...TEACHING_LOAD_KEY, semester, includeClosed],
    queryFn: ({ signal }) => teachingLoadApi.get({ semester, includeClosed }, { signal }),
  });
  const data = load.data;
  const summary = data?.summary;
  const assignable = (data?.teachers || []).filter((teacher) => teacher.role === 'TEACHER');
  const teachers = useMemo(() => (data?.teachers || []).filter((teacher) => (!onlyIdle || teacher.classCount === 0)
    && matches(keyword, teacher.name, teacher.email, teacher.code, ...teacher.classes.map(classKey))), [data, onlyIdle, keyword]);

  const refresh = () => queryClient.invalidateQueries({ queryKey: TEACHING_LOAD_KEY });
  const value = (number) => (summary ? formatCount(number) : '-');

  return (
    <div className="portal-section admin-route-page admin-mgmt">
      <PageHeader
        eyebrow="Học vụ"
        title="Phân công giảng viên"
        description="Mỗi giảng viên đang dạy bao nhiêu lớp và bao nhiêu sinh viên, và lớp nào chưa có giảng viên dùng được."
      />
      <div className="admin-mgmt__toolbar">
        <Select
          value={semester}
          onChange={setSemester}
          aria-label="Lọc theo học kỳ"
          style={{ width: 240 }}
          loading={semesters.isPending}
          options={[
            { value: '', label: 'Mọi học kỳ' },
            ...(semesters.data || []).map((row) => ({ value: row.code, label: `${row.code} - ${row.name}` })),
            { value: NO_SEMESTER, label: 'Lớp chưa gán học kỳ' },
          ]}
        />
        <Space>
          <Switch checked={includeClosed} onChange={setIncludeClosed} aria-label="Gồm cả lớp đã kết thúc" />
          <span>Gồm cả lớp đã kết thúc hoặc ngừng</span>
        </Space>
      </div>
      <MetricStrip
        ariaLabel="Tổng quan phân công"
        maxColumns={5}
        items={[
          { key: 'teachers', label: 'Giảng viên', value: value(summary?.teacherCount), icon: GraduationCap },
          { key: 'idle', label: 'Giảng viên chưa có lớp', value: value(summary?.teachersWithoutClass), icon: UserX },
          { key: 'classes', label: 'Lớp học phần', value: value(summary?.classCount), icon: LayoutGrid },
          { key: 'need', label: 'Lớp cần giảng viên', value: value(summary?.classesWithoutTeacher), icon: AlertTriangle },
          {
            key: 'avg', label: 'Lớp / giảng viên có lớp', value: summary ? String(summary.classesPerTeacher).replace('.', ',') : '-', icon: Users,
          },
        ]}
      />
      {load.error && <Alert type="error" showIcon title={getUserFacingError(load.error, 'Không tải được số liệu phân công.')} />}

      {(data?.classesWithoutTeacher || []).length > 0 && (
        <Card title={`Lớp cần giảng viên (${data.classesWithoutTeacher.length})`} size="small">
          <Table
            size="small"
            rowKey={classKey}
            dataSource={data.classesWithoutTeacher}
            pagination={data.classesWithoutTeacher.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
            columns={[
              { title: 'Môn', dataIndex: 'courseId', width: 100 },
              { title: 'Lớp', dataIndex: 'classId', width: 110 },
              { title: 'Học kỳ', dataIndex: 'semesterId', width: 110, render: (v) => v || '-' },
              { title: 'Số SV', dataIndex: 'studentCount', width: 80, align: 'right' },
              {
                title: 'Vấn đề', dataIndex: 'problem', width: 260,
                render: (problem, row) => (
                  <Space orientation="vertical" size={0}>
                    <Tag color="warning" icon={<AlertTriangle size={12} style={{ marginRight: 4 }} />}>{TEACHING_PROBLEMS[problem] || problem}</Tag>
                    {row.teacherName && <span className="admin-mgmt__muted">Đang ghi: {row.teacherName}</span>}
                  </Space>
                ),
              },
              {
                title: 'Gán giảng viên', key: 'assign',
                render: (_, row) => <AssignTeacher row={row} teachers={assignable} onAssigned={refresh} />,
              },
            ]}
          />
        </Card>
      )}

      <Card title="Số lớp theo giảng viên" size="small">
        <div className="admin-mgmt__toolbar" style={{ marginBottom: 12 }}>
          <Input.Search allowClear placeholder="Tìm giảng viên, email, mã lớp" aria-label="Tìm giảng viên" value={keyword} onChange={(event) => setKeyword(event.target.value)} />
          <Space>
            <Switch checked={onlyIdle} onChange={setOnlyIdle} aria-label="Chỉ giảng viên chưa có lớp" />
            <span>Chỉ giảng viên chưa có lớp</span>
          </Space>
        </div>
        <Table
          size="small"
          rowKey="teacherId"
          loading={load.isPending}
          dataSource={teachers}
          pagination={teachers.length > 20 ? { pageSize: 20 } : false}
          locale={{ emptyText: 'Không có giảng viên phù hợp.' }}
          columns={[
            {
              title: 'Giảng viên', key: 'name',
              render: (_, row) => (
                <div className="admin-mgmt__name">
                  <strong>{row.name || row.email || row.teacherId}</strong>
                  <small>{[row.code, row.email, row.role === 'SENIOR_MENTOR' ? 'Senior Mentor' : ''].filter(Boolean).join(' · ')}</small>
                </div>
              ),
            },
            {
              title: 'Số lớp', dataIndex: 'classCount', width: 90, align: 'right',
              sorter: (a, b) => a.classCount - b.classCount,
              render: (count) => (count === 0 ? <Tag>Chưa có lớp</Tag> : count),
            },
            {
              title: 'Số SV', dataIndex: 'studentCount', width: 90, align: 'right',
              sorter: (a, b) => a.studentCount - b.studentCount,
            },
            {
              title: 'Lớp đang dạy', key: 'classes',
              render: (_, row) => (
                <div className="admin-mgmt__chips">
                  {row.classes.map((item) => (
                    <Tooltip key={classKey(item)} title={`${item.studentCount} sinh viên${item.semesterId ? `, học kỳ ${item.semesterId}` : ''}`}>
                      <Tag>{item.courseId} · {item.classId}</Tag>
                    </Tooltip>
                  ))}
                </div>
              ),
            },
          ]}
        />
      </Card>
    </div>
  );
}
