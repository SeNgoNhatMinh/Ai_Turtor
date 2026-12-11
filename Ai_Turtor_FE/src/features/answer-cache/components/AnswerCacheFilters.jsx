import { Input, Select } from 'antd';
import { RefreshCw } from 'lucide-react';
import ActionButton from '../../../components/common/ActionButton';
import ScopeBar from '../../../components/common/ScopeBar';

const MODE_OPTIONS = [
  { value: '', label: 'Tất cả mode' },
  { value: 'RAG', label: 'RAG' },
  { value: 'CODE', label: 'CODE' },
];

export default function AnswerCacheFilters({
  courseId,
  courseOptions = [],
  loadingCourses = false,
  filters,
  loading,
  onCourseChange,
  onChange,
  onRefresh,
}) {
  return (
    <ScopeBar
      className="answer-cache-filters"
      actions={(
        <ActionButton icon={<RefreshCw size={16} />} loading={loading || loadingCourses} onClick={onRefresh}>
          Làm mới
        </ActionButton>
      )}
    >
      <div className="answer-cache-filters__fields">
        <Select
          showSearch
          aria-label="Môn học"
          placeholder="Chọn môn học"
          value={courseId || undefined}
          options={courseOptions}
          loading={loadingCourses}
          onChange={onCourseChange}
          optionFilterProp="label"
          className="answer-cache-filters__course"
        />
        <Input
          allowClear
          aria-label="Mã lớp"
          placeholder="Mã lớp"
          value={filters.classId}
          onChange={(event) => onChange({ ...filters, classId: event.target.value })}
          className="answer-cache-filters__class"
        />
        <Select
          aria-label="Chế độ trả lời"
          value={filters.mode}
          options={MODE_OPTIONS}
          onChange={(value) => onChange({ ...filters, mode: value })}
          className="answer-cache-filters__mode"
        />
      </div>
    </ScopeBar>
  );
}
