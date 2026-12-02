import { useEffect, useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  BookOpen,
  ChevronDown,
  Copy,
  MessageCircleQuestion,
  Target,
  TrendingUp,
  UserRound,
} from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import { teacherApi } from '../../../services/teacherApi';
import { getUserFacingError } from '../../../services/apiClient';
import { asArray } from '../../../services/normalizers';

const PAGE_SIZE = 5;
// A topic can reach the whole class; past this many chips the list stops being readable.
const STUDENT_CHIP_LIMIT = 12;

const formatNumber = (value) => (Number(value) || 0).toLocaleString('vi-VN');
const studentLabel = (student) => student.name || student.email || student.studentCode || student.studentId;

const SEVERITY_META = {
  HIGH: { label: 'Nhiều SV', tone: 'high' },
  MEDIUM: { label: 'Vài SV', tone: 'medium' },
  INDIVIDUAL: { label: '1 SV', tone: 'individual' },
};

const formatDate = (value) => {
  if (!value) return '';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleDateString('vi-VN');
};

const normalizeInsights = (data) => ({
  studentCount: Number(data?.studentCount) || 0,
  studentsWithSignals: Number(data?.studentsWithSignals) || 0,
  filteredNoiseCount: Number(data?.filteredNoiseCount) || 0,
  updatedAt: data?.updatedAt || '',
  topics: asArray(data?.topics).map((topic) => ({
    topic: topic.topic || 'Chủ đề chưa đặt tên',
    studentCount: Number(topic.studentCount) || 0,
    share: Number(topic.share) || 0,
    severity: SEVERITY_META[topic.severity] ? topic.severity : 'INDIVIDUAL',
    recoveringCount: Number(topic.recoveringCount) || 0,
    lastSeenAt: topic.lastSeenAt || '',
    sampleQuestions: asArray(topic.sampleQuestions),
    sourceTerms: asArray(topic.sourceTerms),
    students: asArray(topic.students),
  })),
  studentsNeedingHelp: asArray(data?.studentsNeedingHelp),
});

function TopicRow({ item, rank, expanded, onToggle, onCopyEmails }) {
  const meta = SEVERITY_META[item.severity];
  const width = Math.max(4, Math.min(100, item.share));
  return (
    <li className={`topic-insight topic-insight--${meta.tone} ${expanded ? 'is-open' : ''}`}>
      <button
        type="button"
        className="topic-insight__head"
        onClick={onToggle}
        aria-expanded={expanded}
      >
        <span className="topic-insight__rank">{rank}</span>
        <span className="topic-insight__main">
          <span className="topic-insight__title">
            <strong title={item.topic}>{item.topic}</strong>
            <em className={`topic-insight__pill topic-insight__pill--${meta.tone}`}>{meta.label}</em>
          </span>
          <span className="topic-insight__bar" aria-hidden="true">
            <span style={{ width: `${width}%` }} />
          </span>
          <span className="topic-insight__meta">
            <span>{formatNumber(item.studentCount)} sinh viên · {item.share.toLocaleString('vi-VN')}% lớp</span>
            {item.recoveringCount > 0 ? (
              <span className="topic-insight__recovering">
                <TrendingUp size={12} /> {item.recoveringCount} đã tiến bộ
              </span>
            ) : null}
            {item.lastSeenAt ? <span>Gần nhất {formatDate(item.lastSeenAt)}</span> : null}
          </span>
        </span>
        <ChevronDown size={16} className="topic-insight__chevron" aria-hidden="true" />
      </button>

      {expanded ? (
        <div className="topic-insight__body">
          <div className="topic-insight__section">
            <span className="topic-insight__label"><UserRound size={13} /> Sinh viên gặp khó</span>
            <div className="topic-insight__students">
              {item.students.slice(0, STUDENT_CHIP_LIMIT).map((student) => (
                <span key={student.studentId} className="topic-insight__student" title={student.email || ''}>
                  {studentLabel(student)}
                </span>
              ))}
              {item.students.length > STUDENT_CHIP_LIMIT ? (
                <span className="topic-insight__student topic-insight__student--more">
                  +{formatNumber(item.students.length - STUDENT_CHIP_LIMIT)} sinh viên khác
                </span>
              ) : null}
            </div>
          </div>

          {item.sampleQuestions.length ? (
            <div className="topic-insight__section">
              <span className="topic-insight__label"><MessageCircleQuestion size={13} /> Câu sinh viên đã hỏi AI</span>
              <ul className="topic-insight__questions">
                {item.sampleQuestions.map((question) => <li key={question}>“{question}”</li>)}
              </ul>
            </div>
          ) : null}

          {item.sourceTerms.length ? (
            <div className="topic-insight__terms">
              {item.sourceTerms.map((term) => <span key={term}>{term}</span>)}
            </div>
          ) : null}

          <div className="topic-insight__actions">
            <span>
              {item.severity === 'INDIVIDUAL'
                ? 'Gợi ý: nhắn riêng hoặc gợi ý tài liệu cho sinh viên này.'
                : 'Gợi ý: dành 10 phút đầu buổi tới để ôn lại chủ đề này cho cả nhóm.'}
            </span>
            <button type="button" onClick={() => onCopyEmails(item)}>
              <Copy size={13} /> Sao chép email nhóm
            </button>
          </div>
        </div>
      ) : null}
    </li>
  );
}

export default function TeacherTopicInsights({ teacherId, courseId, classId, className, triggerToast, refreshToken }) {
  const [filter, setFilter] = useState('shared');
  const [expandedTopic, setExpandedTopic] = useState('');
  const [visibleCount, setVisibleCount] = useState(PAGE_SIZE);

  const query = useQuery({
    queryKey: queryKeys.teacherTopicInsights(teacherId, courseId, classId),
    queryFn: async ({ signal }) => normalizeInsights(
      await teacherApi.getTopicInsights(teacherId, courseId, classId, { signal }),
    ),
    enabled: Boolean(teacherId && courseId),
    staleTime: 30_000,
  });
  const { refetch } = query;

  useEffect(() => {
    if (refreshToken) refetch();
  }, [refreshToken, refetch]);

  useEffect(() => {
    if (!query.error) return;
    triggerToast?.(getUserFacingError(query.error, 'Không thể tải chủ đề cần hỗ trợ.'), 'error');
  }, [query.error, triggerToast]);

  const insights = query.data;
  const sharedTopics = useMemo(
    () => (insights?.topics || []).filter((item) => item.severity !== 'INDIVIDUAL'),
    [insights],
  );
  const individualTopics = useMemo(
    () => (insights?.topics || []).filter((item) => item.severity === 'INDIVIDUAL'),
    [insights],
  );

  const activeFilter = filter === 'shared' && !sharedTopics.length && individualTopics.length ? 'individual' : filter;
  const list = activeFilter === 'shared' ? sharedTopics : individualTopics;
  const visible = list.slice(0, visibleCount);
  const loading = query.isPending && Boolean(teacherId && courseId);

  const copyEmails = async (item) => {
    const emails = item.students.map((student) => student.email).filter(Boolean);
    if (!emails.length) {
      triggerToast?.('Nhóm này chưa có email sinh viên.', 'warning');
      return;
    }
    try {
      await navigator.clipboard.writeText(emails.join(', '));
      triggerToast?.(`Đã sao chép ${emails.length} email.`, 'success');
    } catch {
      triggerToast?.('Trình duyệt không cho phép sao chép.', 'error');
    }
  };

  return (
    <section className="glass-card teacher-insight-panel">
      <div className="teacher-panel-header">
        <div>
          <h3>Chủ đề cần hỗ trợ</h3>
          <p>
            {insights
              ? `${formatNumber(insights.studentsWithSignals)}/${formatNumber(insights.studentCount)} sinh viên có tín hiệu yếu`
                + (insights.updatedAt ? ` · cập nhật ${formatDate(insights.updatedAt)}` : '')
              : 'Xếp hạng theo số sinh viên cùng gặp khó'}
          </p>
        </div>
        <span className="teacher-class-chip">
          <BookOpen size={13} />
          {className || (classId ? `Lớp ${classId}` : 'Chưa chọn lớp')}
        </span>
      </div>

      {loading ? (
        <div className="topic-insights-skeleton" aria-label="Đang tải">
          {[0, 1, 2].map((key) => <span key={key} />)}
        </div>
      ) : !insights?.topics.length ? (
        <div className="teacher-gap-empty">
          <Target size={22} />
          <strong>Chưa phát hiện chủ đề nào cần hỗ trợ</strong>
          <span>Khi sinh viên hỏi AI Tutor hoặc làm quiz, các chủ đề họ còn yếu sẽ được gom và xếp hạng tại đây.</span>
        </div>
      ) : (
        <>
          <div className="topic-insights-tabs" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={activeFilter === 'shared'}
              className={activeFilter === 'shared' ? 'is-active' : ''}
              onClick={() => { setFilter('shared'); setVisibleCount(PAGE_SIZE); setExpandedTopic(''); }}
            >
              Cả nhóm gặp khó <span>{sharedTopics.length}</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeFilter === 'individual'}
              className={activeFilter === 'individual' ? 'is-active' : ''}
              onClick={() => { setFilter('individual'); setVisibleCount(PAGE_SIZE); setExpandedTopic(''); }}
            >
              Từng cá nhân <span>{individualTopics.length}</span>
            </button>
          </div>

          {list.length ? (
            <ol className="topic-insights-list">
              {visible.map((item, index) => (
                <TopicRow
                  key={item.topic}
                  item={item}
                  rank={index + 1}
                  expanded={expandedTopic === item.topic}
                  onToggle={() => setExpandedTopic((current) => (current === item.topic ? '' : item.topic))}
                  onCopyEmails={copyEmails}
                />
              ))}
            </ol>
          ) : (
            <p className="teacher-gap-placeholder">Chưa có chủ đề nào mà từ 2 sinh viên trở lên cùng gặp khó.</p>
          )}

          {list.length > PAGE_SIZE ? (
            <button
              type="button"
              className="topic-insights-more"
              onClick={() => setVisibleCount((count) => (count >= list.length ? PAGE_SIZE : count + PAGE_SIZE))}
            >
              {visibleCount >= list.length ? 'Thu gọn' : `Xem thêm ${Math.min(PAGE_SIZE, list.length - visibleCount)} chủ đề`}
            </button>
          ) : null}

          {insights.studentsNeedingHelp.length ? (
            <div className="topic-insights-students">
              <span className="topic-insight__label"><UserRound size={13} /> Sinh viên nên kèm thêm</span>
              <ul>
                {insights.studentsNeedingHelp.map((student) => (
                  <li key={student.studentId}>
                    <strong title={student.email || ''}>{studentLabel(student)}</strong>
                    <span title={asArray(student.topics).join(' · ')}>{asArray(student.topics).slice(0, 3).join(' · ')}</span>
                    <em>{student.weakTopicCount} chủ đề</em>
                  </li>
                ))}
              </ul>
            </div>
          ) : null}

          {insights.filteredNoiseCount > 0 ? (
            <p className="topic-insights-footnote">
              Đã ẩn {insights.filteredNoiseCount} mục không phải chủ đề kiến thức (tiêu đề kế hoạch, ghi chú tóm tắt).
            </p>
          ) : null}
        </>
      )}
    </section>
  );
}
