import { Sparkles } from 'lucide-react';
import { buildDeepDiveListPrompt } from '../../learning/studySuggestionPrompt';

function LessonDeepDiveCta({ question, answer, onStudy, readOnly = false, disabled = false }) {
  const prompt = buildDeepDiveListPrompt(question, answer);
  if (!prompt || (!readOnly && !onStudy)) return null;

  return (
    <section className="answer-improve-suggestions" aria-label="Học chuyên sâu bài vừa chọn">
      <div className="answer-improve-suggestions__header">
        <strong>Học chuyên sâu</strong>
        <span>
          {readOnly
            ? 'Sinh viên thấy nút này sau bài học để xin các hướng đào sâu hơn, chưa nhảy sang bài kế.'
            : 'Muốn đào sâu bài vừa học? AI sẽ gợi ý thêm hướng từ tài liệu. Bài kế tiếp được gợi ý sau khi hoàn thành bài tập và quiz.'}
        </span>
      </div>
      <div className="answer-improve-suggestions__list">
        <article className={`answer-improve-suggestion${disabled ? ' is-dimmed' : ''}`}>
          <span>Gợi ý các khía cạnh sâu hơn của bài này, chưa nhảy sang bài kế.</span>
          {readOnly ? (
            <em className="answer-improve-suggestion__note">Sinh viên bấm “Học chuyên sâu bài này”</em>
          ) : (
            <div className="answer-improve-suggestion__actions">
              <button
                type="button"
                disabled={disabled}
                onClick={() => onStudy({ text: prompt })}
              >
                <Sparkles size={14} aria-hidden="true" /> Học chuyên sâu bài này
              </button>
            </div>
          )}
        </article>
      </div>
    </section>
  );
}

export default LessonDeepDiveCta;
