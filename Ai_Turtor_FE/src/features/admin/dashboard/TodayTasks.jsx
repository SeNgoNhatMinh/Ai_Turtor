import { useQuery } from '@tanstack/react-query';
import { ArrowUpRight, CheckCircle2, ListTodo, RefreshCw } from 'lucide-react';
import { learningStatisticsApi } from '../../../services/learningStatisticsApi';
import { STATISTICS_STALE_MS, statisticsKey } from '../../learning-statistics/statisticsFormat';
import { todayTasks } from './todayTaskList';
import './TodayTasks.css';

const ALL_TIME = { from: '', to: '' };

/** Same query keys as the statistics page, so opening that page from here does not load the data again. */
function useAllTime(key, loader) {
  return useQuery({
    queryKey: statisticsKey(key, ALL_TIME),
    staleTime: STATISTICS_STALE_MS,
    queryFn: ({ signal }) => loader(ALL_TIME, { signal }),
  });
}

/** The jobs an admin should look at today, each with a number and a link to the matching list. Read-only. */
export default function TodayTasks({ onNavigate }) {
  const replyTimes = useAllTime('reply-times', learningStatisticsApi.replyTimes);
  const unusedClasses = useAllTime('unused-classes', learningStatisticsApi.unusedClasses);
  const attention = useAllTime('attention', learningStatisticsApi.attention);
  const queries = [replyTimes, unusedClasses, attention];
  const loading = queries.some((query) => query.isPending);
  const failed = queries.filter((query) => query.isError && !query.data);
  const tasks = todayTasks({ replyTimes: replyTimes.data, unusedClasses: unusedClasses.data, attention: attention.data });

  return (
    <section className="today-tasks" aria-labelledby="today-tasks-title" aria-busy={loading}>
      <h2 id="today-tasks-title"><ListTodo size={18} aria-hidden /> Việc cần làm hôm nay</h2>
      {tasks.length > 0 && (
        <ul className="today-tasks__list">
          {tasks.map((task) => (
            <li key={task.key} className={task.urgent ? 'today-tasks__item today-tasks__item--urgent' : 'today-tasks__item'}>
              <strong className="today-tasks__count admin-num">{task.count.toLocaleString('vi-VN')}</strong>
              <div className="today-tasks__text">
                <span>{task.title}</span>
                <small>{task.detail}</small>
              </div>
              <button type="button" className="admin-link-button" onClick={() => onNavigate?.(task.to)}>
                {task.action} <ArrowUpRight size={15} aria-hidden />
              </button>
            </li>
          ))}
        </ul>
      )}
      {loading && <p className="today-tasks__note">Đang kiểm tra...</p>}
      {!loading && !failed.length && !tasks.length && (
        <p className="today-tasks__note"><CheckCircle2 size={16} aria-hidden /> Không có việc nào cần xử lý.</p>
      )}
      {failed.length > 0 && (
        <p className="today-tasks__note">
          Chưa tải được đủ dữ liệu, danh sách có thể còn thiếu.
          <button type="button" className="admin-link-button" onClick={() => failed.forEach((query) => query.refetch())}>
            <RefreshCw size={14} aria-hidden /> Thử lại
          </button>
        </p>
      )}
    </section>
  );
}
