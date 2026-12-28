const MIN_CHECKS = 3;

export default function TeacherStrategySummary({ summary }) {
  const rows = Array.isArray(summary?.strategies) ? summary.strategies : [];
  const measured = rows.filter((row) => Number(row.checks) > 0);
  const waiting = rows.filter((row) => Number(row.uses) > 0 && !Number(row.checks));
  const untried = rows.filter((row) => !Number(row.uses) && !Number(row.checks));
  const totalChecks = measured.reduce((sum, row) => sum + Number(row.checks), 0);
  const best = measured.find((row) => row.code === summary?.bestCode
    && Number(row.checks) >= MIN_CHECKS && Number(row.correct) * 2 >= Number(row.checks));

  return (
    <div className="teacher-strategy-summary">
      <div className="teacher-strategy-summary__status">
        <strong>{best ? `Đang ưu tiên: ${best.name}` : 'Chưa đủ căn cứ để chọn cách giảng hiệu quả nhất'}</strong>
        <span>{best
          ? `${best.correct}/${best.checks} câu kiểm tra đúng sau cách giảng này.`
          : 'Cần ít nhất 3 câu kiểm tra cho một cách giảng, với ít nhất một nửa số câu trả lời đúng.'}</span>
      </div>
      <p className="teacher-strategy-summary__count">
        {totalChecks} lượt kiểm tra · {measured.length} cách đã có kết quả
      </p>
      {measured.length > 0 && (
        <ul className="teacher-strategy-summary__list" aria-label="Kết quả các cách giảng đã kiểm tra">
          {measured.map((row) => (
            <li key={row.code}>
              <span>{row.name}</span>
              <strong>{row.correct}/{row.checks} câu đúng</strong>
            </li>
          ))}
        </ul>
      )}
      {waiting.length > 0 && (
        <p className="teacher-strategy-summary__note">
          Đã áp dụng, đang chờ sinh viên làm kiểm tra: {waiting.map((row) => row.name).join(', ')}.
        </p>
      )}
      {untried.length > 0 && (
        <p className="teacher-strategy-summary__note">
          {untried.length} cách giảng chưa được thử; chưa thể đánh giá hiệu quả.
        </p>
      )}
      {rows.length === 0 && (
        <p className="teacher-strategy-summary__note">Chưa có cách giảng nào được ghi nhận cho sinh viên này.</p>
      )}
      <p className="teacher-strategy-summary__explain">
        Số liệu là kết quả câu “Kiểm tra hiểu” ngay sau mỗi cách giảng, không phải điểm tổng kết của sinh viên.
      </p>
    </div>
  );
}
