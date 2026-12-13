import { CircleCheck, ClipboardList } from 'lucide-react';

/** Progress card: how many fields are filled and which ones are still empty, by section. */
export default function ProfileCompletion({ completion, onEdit }) {
  const { filled, total, missing } = completion;
  const isComplete = missing.length === 0;
  const Icon = isComplete ? CircleCheck : ClipboardList;
  return (
    <section className="student-profile-section student-profile-section--full student-profile-completion">
      <div className="student-profile-completion-head">
        <h2><Icon size={18} aria-hidden="true" /> {isComplete ? 'Hồ sơ đã điền đủ' : `Đã điền ${filled}/${total} ô`}</h2>
        {!isComplete && <button type="button" className="student-profile-secondary" onClick={onEdit}>Điền tiếp</button>}
      </div>
      <div
        className="student-profile-progress"
        role="progressbar"
        aria-label="Mức độ hoàn thành hồ sơ"
        aria-valuemin={0}
        aria-valuemax={total}
        aria-valuenow={filled}
      >
        <div style={{ width: `${Math.round((filled / total) * 100)}%` }} />
      </div>
      {!isComplete && (
        <ul>
          {missing.map((section) => (
            <li key={section.title}>
              <strong>{section.title}</strong> còn thiếu {section.labels.length} ô: {section.labels.join(', ')}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
