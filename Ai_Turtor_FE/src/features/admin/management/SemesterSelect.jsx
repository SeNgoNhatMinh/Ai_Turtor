import { useQuery } from '@tanstack/react-query';
import { Select } from 'antd';
import { semestersApi } from '../../../services/adminManagementApi';
import { SEMESTER_STATUS } from './managementFormat';
import { SEMESTERS_KEY } from './managementQueries';

/**
 * Term picker for a class form (Form.Item gives value / onChange). A code saved before the
 * terms came back, and no longer in the list, stays selectable so editing a class keeps it.
 */
export default function SemesterSelect({ value, onChange, disabled, id }) {
  const semesters = useQuery({
    queryKey: SEMESTERS_KEY,
    queryFn: ({ signal }) => semestersApi.list({ signal }),
    staleTime: 60_000,
  });
  const list = semesters.data || [];
  const options = list.map((row) => ({
    value: row.code,
    label: `${row.code} - ${row.name} (${SEMESTER_STATUS[row.status]?.label || row.status})`,
  }));
  if (value && !list.some((row) => row.code === value) && !semesters.isPending) {
    options.push({ value, label: `${value} (không còn trong danh sách học kỳ)` });
  }
  return (
    <Select
      id={id}
      allowClear
      showSearch
      optionFilterProp="label"
      placeholder="Không thuộc học kỳ nào"
      loading={semesters.isPending}
      disabled={disabled}
      value={value || undefined}
      onChange={(next) => onChange?.(next || null)}
      options={options}
    />
  );
}
