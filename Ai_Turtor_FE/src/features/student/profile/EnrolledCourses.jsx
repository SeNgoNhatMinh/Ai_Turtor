import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { CalendarPlus, Search, X } from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import { studentProfileApi } from '../../../services/studentProfileApi';
import {
  EMPTY_FILTERS,
  RATE_FILTERS,
  buildEnrollmentRows,
  filterEnrollments,
  statusLabel,
} from './enrollmentFilters';
import { formatDate } from './studentProfileFormat';

const MISSING = '-';

/** Courses the student is enrolled in, with search, filters and their own correct rate per course. */
export default function EnrolledCourses({ userId, enrollments, isLoading }) {
  const [filters, setFilters] = useState(EMPTY_FILTERS);
  const progress = useQuery({
    queryKey: queryKeys.studentCourseProgress(userId),
    queryFn: () => studentProfileApi.courseProgress(userId),
    enabled: Boolean(userId) && enrollments.length > 0,
    staleTime: 60_000,
  });
  const rows = useMemo(() => buildEnrollmentRows(enrollments, progress.data), [enrollments, progress.data]);
  const statuses = useMemo(
    () => [...new Set(['ACTIVE', 'COMPLETED', ...rows.map((row) => row.status)])].filter(Boolean),
    [rows],
  );
  const visibleRows = filterEnrollments(rows, filters);
  const isFiltered = Object.values(filters).some(Boolean);
  const setFilter = (key) => (event) => {
    const { value } = event.target;
    setFilters((current) => ({ ...current, [key]: value }));
  };
  // Unloaded numbers must not read as "0 questions".
  const numberCell = (value) => (progress.data ? value : progress.isError ? MISSING : '...');

  return (
    <section className="student-profile-section student-profile-section--full">
      <h2>
        Học phần đang ghi danh ({isFiltered ? `${visibleRows.length}/${rows.length}` : rows.length})
      </h2>
      {isLoading && rows.length === 0 ? (
        <p className="student-profile-empty">Đang tải danh sách học phần...</p>
      ) : rows.length === 0 ? (
        <p className="student-profile-empty">
          <CalendarPlus size={18} aria-hidden="true" /> Chưa ghi danh học phần nào.
        </p>
      ) : (
        <>
          <div className="student-profile-filters" role="search" aria-label="Lọc học phần">
            <label className="student-profile-filter-search">
              <span>Tìm môn</span>
              <div>
                <Search size={16} aria-hidden="true" />
                <input
                  type="search"
                  value={filters.search}
                  onChange={setFilter('search')}
                  placeholder="Mã môn, tên môn hoặc lớp"
                />
              </div>
            </label>
            <label>
              <span>Trạng thái</span>
              <select value={filters.status} onChange={setFilter('status')}>
                <option value="">Tất cả</option>
                {statuses.map((status) => <option key={status} value={status}>{statusLabel(status)}</option>)}
              </select>
            </label>
            <label>
              <span>Ghi danh từ ngày</span>
              <input type="date" value={filters.from} max={filters.to || undefined} onChange={setFilter('from')} />
            </label>
            <label>
              <span>Đến ngày</span>
              <input type="date" value={filters.to} min={filters.from || undefined} onChange={setFilter('to')} />
            </label>
            <label>
              <span>Tỉ lệ đúng</span>
              <select value={filters.rate} onChange={setFilter('rate')} disabled={!progress.data}>
                <option value="">Tất cả</option>
                {RATE_FILTERS.map(({ key, label }) => <option key={key} value={key}>{label}</option>)}
              </select>
            </label>
            {isFiltered && (
              <button type="button" className="student-profile-secondary" onClick={() => setFilters(EMPTY_FILTERS)}>
                <X size={16} aria-hidden="true" /> Xóa lọc
              </button>
            )}
          </div>
          {progress.isError && (
            <p className="student-profile-error" role="alert">
              Không tải được số câu hỏi và tỉ lệ đúng. Hãy tải lại trang.
            </p>
          )}
          {visibleRows.length === 0 ? (
            <p className="student-profile-empty">Không có học phần nào khớp với bộ lọc.</p>
          ) : (
            <div className="student-profile-table-wrap">
              <table className="student-profile-table">
                <thead>
                  <tr>
                    <th>Mã môn</th>
                    <th>Tên môn</th>
                    <th>Lớp</th>
                    <th>Trạng thái</th>
                    <th>Ngày ghi danh</th>
                    <th>Số câu đã hỏi</th>
                    <th>Tỉ lệ đúng</th>
                  </tr>
                </thead>
                <tbody>
                  {visibleRows.map((row) => (
                    <tr key={row.key}>
                      <td><strong>{row.courseId || MISSING}</strong></td>
                      <td className="student-profile-course-name">{row.courseName || MISSING}</td>
                      <td>{row.className || MISSING}</td>
                      <td>{statusLabel(row.status) || MISSING}</td>
                      <td>{formatDate(row.enrolledAt) || MISSING}</td>
                      <td>{numberCell(row.questionCount)}</td>
                      <td>
                        {numberCell(row.correctRate === null
                          ? 'Chưa trả lời'
                          : `${row.correctRate}% (đúng ${row.correctCount}/${row.answeredCount})`)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <p className="student-profile-note">
            Tỉ lệ đúng tính trên các câu Kiểm tra hiểu bạn đã trả lời khi học với AI Tutor.
          </p>
        </>
      )}
    </section>
  );
}
