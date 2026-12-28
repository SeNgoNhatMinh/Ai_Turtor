import { Activity, ArrowRight, BookOpenCheck, CircleAlert, GraduationCap, Target } from 'lucide-react';
import { supportLevelPlainLabel } from '../../student/learning/aiSupportPresentation';

const STATUS_LABELS = {
  PENDING: 'Chờ giảng viên xem xét',
  APPROVED: 'Đã được giảng viên duyệt',
  REJECTED: 'Đánh giá đã bị từ chối',
};

function getCheckResult(item) {
  const kind = String(item?.kind || '').toUpperCase();
  if (kind === 'QUIZ_CORRECT') return true;
  if (kind === 'QUIZ_WRONG') return false;
  if (kind === 'STUDENT_ANSWER' && typeof item?.correct === 'boolean') return item.correct;
  return null;
}

function getCheckSummary(evidence) {
  const checks = (Array.isArray(evidence) ? evidence : [])
    .map((item) => ({ item, correct: getCheckResult(item) }))
    .filter(({ correct }) => correct !== null);
  return {
    correct: checks.filter(({ correct }) => correct).length,
    wrong: checks.filter(({ correct }) => !correct).length,
    wrongQuestions: checks.filter(({ correct }) => !correct)
      .map(({ item }) => String(item?.quizQuestion || '').trim())
      .filter(Boolean).slice(0, 2),
  };
}

function reviewDate(value) {
  if (!value) return '';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : new Intl.DateTimeFormat('vi-VN', {
    day: '2-digit', month: '2-digit', year: 'numeric',
  }).format(date);
}

export default function StudentLearningSnapshot({ aiReview, improveTopics = [], supportLevel }) {
  const { review, rosterRow, loading, error } = aiReview;
  const level = supportLevelPlainLabel(rosterRow?.currentSupportLevel || supportLevel || review?.currentSupportLevel);
  const reliableReview = review && !review.evaluationError
    && (review.assessmentVersion ?? 1) >= 2 && review.status !== 'REJECTED';
  const results = reliableReview ? getCheckSummary(review.evidence) : { correct: 0, wrong: 0, wrongQuestions: [] };
  const checked = results.correct + results.wrong;
  const needs = [...new Set((Array.isArray(improveTopics) ? improveTopics : [])
    .map((item) => String(item || '').trim()).filter(Boolean))].slice(0, 5);
  const strengths = reliableReview && Array.isArray(review.strengths)
    ? review.strengths.map((item) => String(item || '').trim()).filter(Boolean).slice(0, 3) : [];
  const dated = reliableReview ? reviewDate(review.createdAt) : '';

  return (
    <section className="student-rag-card student-learning-snapshot" aria-label="Tổng quan học tập của sinh viên">
      <header className="student-learning-snapshot__header">
        <span className="student-learning-snapshot__icon"><Activity size={20} aria-hidden="true" /></span>
        <div className="student-learning-snapshot__heading">
          <span className="student-learning-snapshot__eyebrow">TỔNG QUAN THEO MÔN HỌC</span>
          <h5>Sinh viên đang cần hỗ trợ gì?</h5>
          <p>Dựa trên lượt học và đánh giá gần nhất của sinh viên trong môn này.</p>
        </div>
        {!loading && !error && (
          <span className={`student-learning-snapshot__status${review?.status === 'PENDING' ? ' is-pending'
            : review?.status === 'REJECTED' ? ' is-rejected' : ''}`}>
            {review ? STATUS_LABELS[review.status] || 'Có đánh giá gần nhất' : 'Chưa có đánh giá AI'}
          </span>
        )}
      </header>

      {loading ? <p className="student-rag-card__hint">Đang tải kết quả học tập…</p> : error ? (
        <p className="student-rag-card__hint">Chưa tải được kết quả học tập. Vui lòng thử lại.</p>
      ) : (
        <>
          <dl className="student-learning-snapshot__stats">
            <div>
              <dt><GraduationCap size={15} aria-hidden="true" /> Mức hỗ trợ hiện tại</dt>
              <dd>{level || 'Chưa có dữ liệu'}</dd>
              <small>Cách AI đang dạy, không phải điểm năng lực</small>
            </div>
            <div>
              <dt><BookOpenCheck size={15} aria-hidden="true" /> Lượt hỏi trong môn</dt>
              <dd>{rosterRow?.totalQuestions ?? '—'}</dd>
              <small>Tính trong môn học đang xem</small>
            </div>
            <div>
              <dt><Target size={15} aria-hidden="true" /> Kiểm tra gần nhất</dt>
              <dd>{checked ? `${results.correct}/${checked} câu đúng` : 'Chưa có kết quả chấm'}</dd>
              <small>{checked ? `${results.wrong} câu cần xem lại · chỉ trong kỳ đánh giá gần nhất`
                : 'Chưa thể kết luận mức hiểu bài'}</small>
            </div>
          </dl>

          {checked > 0 && (
            <div className="student-learning-snapshot__check-visual" role="img"
              aria-label={`${results.correct} câu đúng, ${results.wrong} câu sai trong kỳ đánh giá gần nhất`}>
              <span style={{ width: `${Math.round(results.correct / checked * 100)}%` }} />
            </div>
          )}

          <div className="student-learning-snapshot__insights">
            <section className="student-learning-snapshot__insight is-needs">
              <div className="student-learning-snapshot__insight-title">
                <CircleAlert size={17} aria-hidden="true" />
                <strong>Ưu tiên củng cố</strong>
                {needs.length > 0 && <small>{needs.length} chủ đề</small>}
              </div>
              {needs.length ? <ul>{needs.map((item) => <li key={item}>{item}</li>)}</ul> : (
                <p>{results.wrong > 0
                  ? 'Có câu kiểm tra sai, nhưng chưa xác định được chủ đề yếu. Xem câu cần kiểm tra lại bên dưới.'
                  : 'Chưa đủ bằng chứng để xác định chủ đề cần củng cố.'}</p>
              )}
            </section>
            <section className="student-learning-snapshot__insight is-strengths">
              <div className="student-learning-snapshot__insight-title">
                <BookOpenCheck size={17} aria-hidden="true" />
                <strong>Điểm mạnh AI ghi nhận</strong>
              </div>
              {strengths.length ? <ul>{strengths.map((item) => <li key={item}>{item}</li>)}</ul> : (
                <p>Đánh giá gần nhất chưa ghi nhận điểm mạnh cụ thể.</p>
              )}
            </section>
          </div>

          {results.wrongQuestions.length > 0 && (
            <div className="student-learning-snapshot__questions">
              <strong>Câu kiểm tra cần xem lại</strong>
              <ul>{results.wrongQuestions.map((question, index) => <li key={`${index}-${question}`}>{question}</li>)}</ul>
            </div>
          )}

          {review?.status === 'PENDING' && reliableReview && review.suggestedSupportLevel && (
            <div className="student-learning-snapshot__action">
              <ArrowRight size={16} aria-hidden="true" />
              <span>AI đề xuất <strong>{supportLevelPlainLabel(review.suggestedSupportLevel)}</strong>.
                Xem đánh giá và bằng chứng bên dưới trước khi xác nhận.</span>
            </div>
          )}
          <p className="student-learning-snapshot__footnote">
            {dated ? `Đánh giá gần nhất: ${dated}. ` : ''}
            Kết quả kiểm tra ở đây chỉ thuộc kỳ đánh giá gần nhất; xem “Tóm tắt toàn bộ lịch sử học trong môn” để đối chiếu dài hạn.
          </p>
        </>
      )}
    </section>
  );
}
