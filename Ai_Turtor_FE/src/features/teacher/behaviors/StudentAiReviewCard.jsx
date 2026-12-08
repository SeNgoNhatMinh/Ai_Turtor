import { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, Button, Input, Select, Tag } from 'antd';
import { ChevronRight, Sparkles } from 'lucide-react';
import { teacherReviewApi } from '../../../services/teacherReviewApi';
import { useRealtimeEvent } from '../../realtime/realtimeContext';
import './StudentAiReviewCard.css';

const { TextArea } = Input;

const LEVEL_LABELS = {
  HIGH_SUPPORT: 'Hỗ trợ cao',
  STANDARD: 'Tiêu chuẩn',
  CHALLENGE: 'Thử thách',
};
const levelLabel = (level) => LEVEL_LABELS[level] || level || 'Tiêu chuẩn';

/** Kept in step with AdaptiveReviewPrompts.ASSESSMENT_VERSION on the backend. */
const ASSESSMENT_VERSION = 2;

/**
 * Reviews assessed by the old prompt never reached the AI with their evidence
 * (the prompt was cut to fit the model), so their summary says "no data".
 */
const isStaleAssessment = (review) => review?.status === 'PENDING'
  && !review.evaluationError
  && (review.assessmentVersion ?? 1) < ASSESSMENT_VERSION
  && Array.isArray(review.evidence) && review.evidence.length > 0;

const STATUS_LABELS = {
  PENDING: 'Chờ nhận xét',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Đã từ chối',
};
const TRIGGER_HISTORY_LABELS = {
  EARLY_REPEATED_MISTAKES: 'Đánh giá sớm do sai lặp lại',
  EARLY_CONSISTENT_SUCCESS: 'Đánh giá sớm do làm đúng liên tục',
};

/** AI text sometimes quotes level codes ("HIGH_SUPPORT"); show the teacher-facing names. */
const readableLevels = (text) => String(text || '')
  .replace(/\b(HIGH_SUPPORT|STANDARD|CHALLENGE)\b/g, (code) => LEVEL_LABELS[code] || code);

function formatDate(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  return new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeStyle: 'short' }).format(date);
}

function previewText(value, limit = 160) {
  const text = String(value || '');
  return text.length > limit ? `${text.slice(0, limit)}…` : text;
}

function enrichEvidence(evidence) {
  const latestQuestionByConversation = new Map();
  return (Array.isArray(evidence) ? evidence : []).map((item) => {
    const kind = String(item?.kind || '').toUpperCase();
    const conversationId = String(item?.conversationId || '');
    if (kind === 'STUDENT_QUESTION') {
      const question = String(item?.content || '');
      latestQuestionByConversation.set(conversationId, question);
      return {
        ...item,
        topic: item?.topic || previewText(question, 120),
        aiAssessment: item?.aiAssessment
          || 'AI lưu câu hỏi làm ngữ cảnh học tập; việc đặt câu hỏi tự nó không phải bằng chứng sinh viên yếu kiến thức.',
      };
    }
    if (kind !== 'STUDENT_ANSWER' && !kind.startsWith('QUIZ')) return item;

    const studentQuestion = item?.studentQuestion || latestQuestionByConversation.get(conversationId) || '';
    const knownResult = kind === 'QUIZ_WRONG' || kind === 'QUIZ_CORRECT' || typeof item?.correct === 'boolean';
    const skipped = item?.skipped === true || (!knownResult && item?.correct == null) || !item?.selectedKey;
    const aiAssessment = item?.aiAssessment || (skipped
      ? 'AI chưa chấm mục này vì sinh viên chưa chọn đáp án; không tính là trả lời sai.'
      : item?.correct === true || kind === 'QUIZ_CORRECT'
        ? `AI ghi nhận sinh viên trả lời đúng câu kiểm tra này (${item?.selectedKey}). Đây chưa phải bằng chứng làm chủ toàn bộ chủ đề.`
        : `AI ghi nhận sinh viên trả lời sai: chọn ${item?.selectedKey}, đáp án đúng ${item?.correctKey || 'chưa có dữ liệu'}. Một lần sai riêng lẻ chưa đủ kết luận lỗ hổng lặp lại.`);
    return { ...item, studentQuestion, topic: item?.topic || studentQuestion || item?.quizQuestion, aiAssessment };
  });
}

function isWrongEvidence(item) {
  return item?.kind === 'QUIZ_WRONG' || (item?.kind === 'STUDENT_ANSWER' && item?.correct === false);
}

function EvidenceItem({ item, index }) {
  const [expanded, setExpanded] = useState(false);
  const student = String(item?.role || '').toUpperCase() === 'STUDENT';
  const kind = String(item?.kind || '').toUpperCase();
  const isAnswer = kind === 'STUDENT_ANSWER' || kind.startsWith('QUIZ');
  const wrong = kind === 'QUIZ_WRONG' || (kind === 'STUDENT_ANSWER' && item?.correct === false);
  const correct = kind === 'QUIZ_CORRECT' || (kind === 'STUDENT_ANSWER' && item?.correct === true);
  const skipped = isAnswer && !wrong && !correct && (item?.skipped === true || item?.correct == null || !item?.selectedKey);
  const when = formatDate(isAnswer ? item?.eventAt || item?.answeredAt || item?.createdAt : item?.createdAt);
  const status = isAnswer ? (wrong ? 'Sai' : correct ? 'Đúng' : 'Bỏ qua') : student ? 'Câu hỏi' : 'AI';
  const tone = wrong ? 'wrong' : correct ? 'correct' : skipped ? 'skipped' : student ? 'question' : 'ai';
  const headline = isAnswer ? (item?.quizQuestion || 'Câu kiểm tra') : (item?.content || 'Không có nội dung');
  const selectedAnswer = [item?.selectedKey, item?.selectedText].filter(Boolean).join('. ');
  const correctAnswer = [item?.correctKey, item?.correctText].filter(Boolean).join('. ');
  return (
    <article className={`adaptive-review-evidence is-${tone}`}>
      <button type="button" onClick={() => setExpanded((value) => !value)} aria-expanded={expanded}>
        <span className="adaptive-review-evidence__index">{index + 1}</span>
        <span className="adaptive-review-evidence__body">
          <span className="adaptive-review-evidence__topline">
            <span className={`adaptive-review-evidence__status is-${tone}`}>{status}</span>
            {isAnswer && item?.quizIndex != null
              ? <span className="adaptive-review-evidence__chip">Kiểm tra {Number(item.quizIndex) + 1}</span> : null}
            {item?.recheck ? <span className="adaptive-review-evidence__chip">Kiểm tra lại</span> : null}
            {when ? <time>{when}</time> : null}
          </span>
          <strong>{previewText(headline, 180)}</strong>
          {isAnswer ? (
            <small>{skipped ? 'Sinh viên chưa chọn đáp án' : `Chọn ${item?.selectedKey || '—'} · Đáp án ${item?.correctKey || '—'}`}</small>
          ) : null}
        </span>
        <ChevronRight size={16} className={expanded ? 'is-expanded' : ''} />
      </button>
      {expanded && (
        <div className="adaptive-review-evidence__detail">
          {isAnswer && item?.studentQuestion ? (
            <div className="adaptive-review-evidence__block"><span>Câu hỏi trong chat</span><p>{item.studentQuestion}</p></div>
          ) : null}
          {isAnswer ? (
            <div className="adaptive-review-evidence__block"><span>Câu kiểm tra</span><p>{item?.quizQuestion || '—'}</p></div>
          ) : (
            <div className="adaptive-review-evidence__block">
              <span>{student ? 'Câu hỏi của sinh viên' : 'Nội dung'}</span>
              <p>{item?.content || 'Không có nội dung log.'}</p>
            </div>
          )}
          {isAnswer && (item?.quizOptions || []).length > 0 ? (
            <ul className="adaptive-review-evidence__choices">
              {item.quizOptions.map((option) => {
                const picked = option.key === item?.selectedKey;
                const right = option.key === item?.correctKey;
                return (
                  <li key={option.key} className={`${picked ? 'is-picked' : ''} ${right ? 'is-right' : ''}`.trim()}>
                    <b>{option.key}</b>
                    <span>{option.text}</span>
                    {right ? <em>Đáp án</em> : null}
                    {picked ? <em>{correct ? 'Đã chọn' : 'Sinh viên chọn'}</em> : null}
                  </li>
                );
              })}
            </ul>
          ) : isAnswer ? (
            <div className="adaptive-review-evidence__pair">
              <div><span>Sinh viên chọn</span><strong>{skipped ? 'Chưa trả lời' : selectedAnswer || '—'}</strong></div>
              {!skipped ? <div><span>Đáp án đúng</span><strong>{correctAnswer || '—'}</strong></div> : null}
            </div>
          ) : null}
          {item?.quizExplanation ? (
            <div className="adaptive-review-evidence__block"><span>Giải thích đáp án</span><p>{item.quizExplanation}</p></div>
          ) : null}
          {item?.aiAssessment ? (
            <div className="adaptive-review-evidence__assessment"><strong>AI ghi nhận</strong><p>{item.aiAssessment}</p></div>
          ) : null}
        </div>
      )}
    </article>
  );
}

/** On-demand AI reading of the student's whole chat history in this course. Never changes the level. */
function StudentCourseSummary({ studentId, courseId, classId }) {
  const [requested, setRequested] = useState(false);
  const summaryQuery = useQuery({
    queryKey: ['teacher', 'student-course-summary', studentId, courseId, classId],
    queryFn: ({ signal }) => teacherReviewApi.getStudentCourseSummary(studentId, courseId, classId, { signal }),
    enabled: requested && Boolean(studentId && courseId),
    staleTime: 60_000,
  });
  const data = summaryQuery.data;
  return (
    <section className="adaptive-course-summary">
      <div className="adaptive-review-section-heading">
        <div>
          <h4><Sparkles size={15} /> Tóm tắt toàn bộ lịch sử học trong môn</h4>
          <p>AI đọc mọi buổi học của sinh viên trong môn này. Chỉ để giảng viên quan sát, không đổi mức hỗ trợ.</p>
        </div>
        <Button
          size="small"
          loading={summaryQuery.isFetching}
          onClick={() => { if (data) summaryQuery.refetch(); else setRequested(true); }}
        >
          {data ? 'Tạo lại tóm tắt' : 'AI tóm tắt toàn bộ lịch sử'}
        </Button>
      </div>
      {summaryQuery.isError && (
        <Alert type="error" showIcon message="Không tạo được tóm tắt"
          description={summaryQuery.error?.message || 'Thử lại sau ít phút.'} />
      )}
      {data && <CourseSummaryBody data={data} />}
    </section>
  );
}

const PREVIEW_ROWS = 4;

function CourseSummaryBody({ data }) {
  const [allConcepts, setAllConcepts] = useState(false);
  const [allHistory, setAllHistory] = useState(false);
  const answered = Number(data.quizAnswered) || 0;
  const stats = [
    { label: 'Câu đã hỏi', value: data.totalQuestions ?? 0 },
    { label: 'Câu kiểm tra đã làm', value: `${answered}/${data.quizGiven ?? 0}` },
    { label: 'Đúng', value: answered ? `${data.quizCorrect ?? 0} · ${data.quizCorrectPercent ?? 0}%` : '—', tone: 'correct' },
    { label: 'Sai', value: data.quizWrong ?? 0, tone: 'wrong' },
    { label: 'Bỏ qua', value: data.quizSkipped ?? 0, tone: 'skipped' },
  ];
  const lists = [
    { title: 'Điểm mạnh', items: data.strengths },
    { title: 'Cần củng cố', items: data.knowledgeGaps },
  ].filter((list) => list.items?.length);
  const concepts = data.difficultConcepts || [];
  const history = [...(data.levelHistory || [])]
    .sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || '')));
  const shownConcepts = allConcepts ? concepts : concepts.slice(0, PREVIEW_ROWS);
  const shownHistory = allHistory ? history : history.slice(0, PREVIEW_ROWS);

  return (
    <div className="adaptive-course-summary__body">
      {!data.modelGenerated && (
        <Alert type="warning" showIcon message="Đây là tóm tắt theo số liệu thô vì AI tạm thời không khả dụng." />
      )}
      <dl className="adaptive-course-summary__stats">
        {stats.map((stat) => (
          <div key={stat.label} className={stat.tone ? `is-${stat.tone}` : undefined}>
            <dt>{stat.label}</dt>
            <dd>{stat.value}</dd>
          </div>
        ))}
      </dl>

      <div className="adaptive-course-summary__narrative">
        <p>{readableLevels(data.aiSummary)}</p>
        {data.trajectory ? (
          <p><span>Tiến triển</span>{readableLevels(data.trajectory)}</p>
        ) : null}
      </div>

      {lists.length > 0 && (
        <div className={`adaptive-review-summary__columns${lists.length === 1 ? ' adaptive-review-summary__columns--single' : ''}`}>
          {lists.map((list) => (
            <div key={list.title}>
              <strong>{list.title}</strong>
              <ul>{list.items.map((item) => <li key={item}>{readableLevels(item)}</li>)}</ul>
            </div>
          ))}
        </div>
      )}

      {data.teachingRecommendations?.length > 0 && (
        <div className="adaptive-course-summary__block">
          <h5>Gợi ý cho giảng viên</h5>
          <ul className="adaptive-course-summary__tips">
            {data.teachingRecommendations.map((item) => <li key={item}>{readableLevels(item)}</li>)}
          </ul>
        </div>
      )}

      {concepts.length > 0 && (
        <div className="adaptive-course-summary__block">
          <h5>Câu kiểm tra hay sai / bỏ qua</h5>
          <ul className="adaptive-course-summary__concepts">
            {shownConcepts.map((concept) => (
              <li key={concept.concept}>
                <span className="adaptive-course-summary__concept-text">{concept.concept}</span>
                <span className="adaptive-course-summary__badges">
                  {concept.wrongCount > 0 ? <span className="is-wrong">Sai {concept.wrongCount}</span> : null}
                  {concept.skippedCount > 0 ? <span className="is-skipped">Bỏ qua {concept.skippedCount}</span> : null}
                </span>
              </li>
            ))}
          </ul>
          {concepts.length > PREVIEW_ROWS && (
            <Button type="link" size="small" onClick={() => setAllConcepts((value) => !value)}>
              {allConcepts ? 'Thu gọn' : `Xem tất cả (${concepts.length})`}
            </Button>
          )}
        </div>
      )}

      {history.length > 0 && (
        <div className="adaptive-course-summary__block">
          <h5>Lịch sử mức hỗ trợ <small>mới nhất trước</small></h5>
          <ol className="adaptive-course-summary__history">
            {shownHistory.map((entry) => {
              const changed = entry.toLevel && entry.toLevel !== entry.fromLevel;
              return (
                <li key={entry.reviewId}>
                  <div className="adaptive-course-summary__history-main">
                    <span className="adaptive-course-summary__history-count">Sau {entry.questionCount ?? 0} câu</span>
                    {changed ? (
                      <span>{levelLabel(entry.fromLevel)} → <strong>{levelLabel(entry.toLevel)}</strong></span>
                    ) : (
                      <span>Giữ <strong>{levelLabel(entry.fromLevel || entry.toLevel)}</strong></span>
                    )}
                    <Tag color={entry.status === 'APPROVED' ? 'green' : entry.status === 'REJECTED' ? 'default' : 'gold'}>
                      {STATUS_LABELS[entry.status] || entry.status || 'Chờ nhận xét'}
                    </Tag>
                  </div>
                  <small>
                    {TRIGGER_HISTORY_LABELS[entry.triggerType] || 'Đánh giá theo chu kỳ'}
                    {entry.createdAt ? ` · ${formatDate(entry.createdAt)}` : ''}
                  </small>
                </li>
              );
            })}
          </ol>
          {history.length > PREVIEW_ROWS && (
            <Button type="link" size="small" onClick={() => setAllHistory((value) => !value)}>
              {allHistory ? 'Thu gọn' : `Xem tất cả (${history.length})`}
            </Button>
          )}
        </div>
      )}
    </div>
  );
}

/**
 * The AI's latest assessment of the student, inside the "how AI supports this
 * student" panel. Teaching approaches from the review are already applied by
 * the AI; only the suggested support level waits for the teacher's decision.
 */
export default function StudentAiReviewCard({ studentId, courseId, classId, aiReview, triggerToast }) {
  const { review, rosterRow, reviewsKey, loading, error, refetch } = aiReview;
  const queryClient = useQueryClient();
  const [decision, setDecision] = useState('APPROVE');
  const [supportLevel, setSupportLevel] = useState('');
  const [feedback, setFeedback] = useState('');
  const [saving, setSaving] = useState(false);
  const [retrying, setRetrying] = useState(false);
  const [showEvidence, setShowEvidence] = useState(false);
  const triggerToastRef = useRef(triggerToast);
  useEffect(() => { triggerToastRef.current = triggerToast; }, [triggerToast]);

  // Reset the decision form only when another review (or its status) is shown, not on every refetch.
  const reviewKey = review ? `${review.id}:${review.status}` : '';
  const [formKey, setFormKey] = useState('');
  if (reviewKey !== formKey) {
    setFormKey(reviewKey);
    setDecision('APPROVE');
    setSupportLevel(review?.suggestedSupportLevel || 'STANDARD');
    setFeedback(review?.teacherFeedback || '');
    setShowEvidence(false);
  }

  useRealtimeEvent(['ADAPTIVE_LEARNING_REVIEW_CREATED', 'STUDENT_QUESTION_ANSWERED'], (event) => {
    const data = event?.data || {};
    if ((!data.courseId || data.courseId === courseId) && (!data.classId || data.classId === classId)
      && (!data.studentId || data.studentId === studentId)) {
      refetch();
    }
  });

  const retryEvaluation = async () => {
    if (!review?.id || retrying) return;
    setRetrying(true);
    try {
      const updated = await teacherReviewApi.retryAdaptiveLearningReview(review.id);
      queryClient.setQueryData(reviewsKey, (current = []) => current.map((item) => (item.id === review.id ? updated : item)));
      refetch();
    } catch {
      // The background scheduler keeps retrying; nothing to tell the teacher here.
    } finally {
      setRetrying(false);
    }
  };

  const stale = isStaleAssessment(review);
  const incomplete = Boolean(review?.evaluationError) || stale;

  // One automatic repair attempt when an incomplete or outdated review is opened.
  const autoRetriedRef = useRef('');
  useEffect(() => {
    if (!review?.id || review.status !== 'PENDING' || !incomplete) return undefined;
    if (autoRetriedRef.current === review.id) return undefined;
    autoRetriedRef.current = review.id;
    const timer = window.setTimeout(() => { retryEvaluation(); }, 800);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [review?.id, review?.status, incomplete]);

  const submitDecision = async () => {
    if (!review || saving) return;
    if (incomplete) {
      triggerToastRef.current?.('Đánh giá tự động chưa xong. Hệ thống đang chạy lại — đợi kết quả rồi nhận xét.');
      return;
    }
    setSaving(true);
    try {
      // No strategy selection is sent: the AI already applies every strategy of the review.
      const updated = await teacherReviewApi.decideAdaptiveLearningReview(review.id, {
        decision,
        teacherFeedback: feedback.trim(),
        supportLevel: decision === 'MODIFY' ? (supportLevel || review.suggestedSupportLevel) : review.suggestedSupportLevel,
      });
      queryClient.setQueryData(reviewsKey, (current = []) => current.map((item) => (item.id === review.id ? updated : item)));
      queryClient.invalidateQueries({ queryKey: ['teacher', 'student-teaching-rag'] });
      queryClient.invalidateQueries({ queryKey: ['teacher', 'student-strategies'] });
      triggerToastRef.current?.('Đã lưu quyết định và nhận xét của giảng viên.');
      refetch();
    } catch (saveError) {
      triggerToastRef.current?.(saveError?.message || 'Không lưu được nhận xét.');
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <section className="student-rag-card"><p className="student-rag-card__hint">Đang tải đánh giá của AI…</p></section>;
  if (error) {
    return (
      <section className="student-rag-card">
        <h5>Đánh giá gần nhất của AI</h5>
        <p className="student-rag-card__hint">Chưa tải được đánh giá của AI. Thử lại sau ít phút.</p>
      </section>
    );
  }

  if (!review) {
    const cycle = rosterRow?.cycleSize ?? 5;
    return (
      <section className="student-rag-card">
        <h5>Đánh giá gần nhất của AI</h5>
        <p className="student-rag-card__hint">
          AI chưa đánh giá sinh viên này. AI đánh giá sau mỗi {cycle} câu hỏi, hoặc sớm hơn khi sai lặp lại hay làm đúng liên tục.
          {rosterRow ? ` Đã hỏi ${rosterRow.totalQuestions ?? 0} câu, chu kỳ hiện tại ${rosterRow.questionsInCurrentCycle ?? 0}/${cycle}.` : ''}
        </p>
        <div className="adaptive-review-levels">
          <div><small>Mức hỗ trợ hiện tại</small><strong>{levelLabel(rosterRow?.currentSupportLevel)}</strong></div>
          <div><small>AI đề xuất</small><strong className="is-suggested">Chưa có</strong></div>
        </div>
        <StudentCourseSummary studentId={studentId} courseId={courseId} classId={classId} />
      </section>
    );
  }

  const evidence = enrichEvidence(review.evidence);
  const wrongCount = evidence.filter(isWrongEvidence).length;
  const levelChange = review.suggestedSupportLevel && review.suggestedSupportLevel !== review.currentSupportLevel;

  return (
    <section className="student-rag-card student-ai-review">
      <div className="student-ai-review__head">
        <div>
          <h5>Đánh giá gần nhất của AI</h5>
          <span className="adaptive-review-eyebrow">
            Sau {review.questionCount ?? review.completedSessionCount ?? 0} câu hỏi trong môn
            {review.createdAt ? ` · ${formatDate(review.createdAt)}` : ''}
          </span>
        </div>
        <div className="student-ai-review__tags">
          <Tag color={review.status === 'PENDING' ? 'gold' : review.status === 'APPROVED' ? 'green' : 'default'}>
            {STATUS_LABELS[review.status] || review.status}
          </Tag>
          {review.triggerType === 'EARLY_REPEATED_MISTAKES' && <Tag color="red">Đánh giá sớm · lỗi lặp lại</Tag>}
          {review.triggerType === 'EARLY_CONSISTENT_SUCCESS' && <Tag color="green">Đánh giá sớm · làm đúng liên tục</Tag>}
        </div>
      </div>

      {review.evaluationError ? (
        <Alert type="info" showIcon message="Đang hoàn tất đánh giá tự động"
          description={retrying ? 'Đang cập nhật…' : 'Hệ thống đang tự chạy lại đánh giá. Đợi kết quả rồi nhận xét.'} />
      ) : stale ? (
        <Alert type="info" showIcon message="AI đang đánh giá lại với đầy đủ dữ liệu"
          description={retrying
            ? 'Đang đọc lại câu hỏi và kết quả kiểm tra của chu kỳ này…'
            : `Bản đánh giá này được tạo trước khi AI đọc được bằng chứng (${review.evidence.length} mục). Hệ thống đang chạy lại; đợi kết quả rồi nhận xét.`} />
      ) : null}

      <div className="adaptive-review-summary">
        <h4>Nhận định của AI</h4>
        <p>{stale ? 'Đang cập nhật nhận định…' : (review.summary || 'Chưa có nhận định.')}</p>
        {!stale && (review.strengths || []).length > 0 && (
          <div className="adaptive-review-summary__columns adaptive-review-summary__columns--single">
            <div><strong>Điểm mạnh</strong><ul>{review.strengths.map((item) => <li key={item}>{item}</li>)}</ul></div>
          </div>
        )}
      </div>

      <div className="adaptive-review-levels">
        <div><small>Mức hỗ trợ trước đánh giá</small><strong>{levelLabel(review.currentSupportLevel)}</strong></div>
        <div><small>AI đề xuất</small><strong className="is-suggested">{levelLabel(review.suggestedSupportLevel)}</strong></div>
      </div>

      {review.status === 'PENDING' ? (
        <section className="adaptive-review-decision">
          <h4>Nhận xét của giảng viên</h4>
          <p className="adaptive-review-decision__hint">
            AI đã tự áp dụng cách giảng ở phần bên dưới.
            {levelChange ? ' Mức hỗ trợ đề xuất chỉ đổi trong chat sau khi bạn đồng ý hoặc chỉnh.' : ''}
            {' '}Từ chối sẽ đưa sinh viên về cách giảng mặc định. Nhận xét là tùy chọn.
          </p>
          <TextArea value={feedback} onChange={(event) => setFeedback(event.target.value)} maxLength={5000}
            showCount rows={2} placeholder="Ghi chú thêm (không bắt buộc)…" />
          <div className="adaptive-review-decision__choices">
            <label>Quyết định
              <Select value={decision} onChange={setDecision} options={[
                { value: 'APPROVE', label: 'Đồng ý với AI' },
                { value: 'MODIFY', label: 'Chỉnh mức hỗ trợ' },
                { value: 'REJECT', label: 'Từ chối, về mặc định' },
              ]} />
            </label>
            {decision === 'MODIFY' && (
              <label>Mức hỗ trợ
                <Select value={supportLevel || review.suggestedSupportLevel || 'STANDARD'} onChange={setSupportLevel}
                  options={Object.entries(LEVEL_LABELS).map(([value, label]) => ({ value, label }))} />
              </label>
            )}
          </div>
          <Button type="primary" block loading={saving} disabled={incomplete || retrying}
            onClick={submitDecision}>
            {decision === 'APPROVE' ? 'Đã đọc · Đồng ý' : decision === 'MODIFY' ? 'Đã đọc · Lưu mức mới' : 'Đã đọc · Từ chối'}
          </Button>
        </section>
      ) : (
        <Alert type="success" showIcon message={`Đã xử lý: ${STATUS_LABELS[review.status] || review.status}`}
          description={review.teacherFeedback || 'Không có ghi chú giảng viên.'} />
      )}

      <section className="adaptive-review-logs">
        <Button size="small" onClick={() => setShowEvidence((value) => !value)} aria-expanded={showEvidence}>
          {showEvidence ? 'Ẩn bằng chứng' : `Xem bằng chứng (${evidence.length} mục · ${wrongCount} câu sai)`}
        </Button>
        {showEvidence && (evidence.length
          ? evidence.map((item, index) => (
            <EvidenceItem key={`${item.messageId || index}-${item.kind || 'evidence'}-${item.quizIndex ?? index}`}
              item={item} index={index} />
          ))
          : <p className="student-rag-card__hint">Không có log bằng chứng.</p>)}
      </section>

      <StudentCourseSummary studentId={studentId} courseId={courseId} classId={classId} />
    </section>
  );
}
