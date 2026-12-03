import { useEffect, useState } from 'react';
// Three pulsing dots: the conversational "tutor is answering" cue.

const STEPS = [
  'Đang phân tích yêu cầu học tập',
  'Đang đối chiếu tài liệu môn học',
  'Đang chuẩn bị nội dung bài giảng',
];

function ChatLoadingSteps({ retrying = false }) {
  const [stepIndex, setStepIndex] = useState(0);
  const [isTakingLonger, setIsTakingLonger] = useState(false);

  useEffect(() => {
    const timer = window.setInterval(() => {
      setStepIndex((current) => Math.min(current + 1, STEPS.length - 1));
    }, 2200);
    const fallbackTimer = window.setTimeout(() => setIsTakingLonger(true), 10000);
    return () => {
      window.clearInterval(timer);
      window.clearTimeout(fallbackTimer);
    };
  }, []);

  return (
    <div className="chat-loading-steps" role="status" aria-live="polite">
      <span className="chat-typing-dots" aria-hidden="true"><i /><i /><i /></span>
      <div>
        <span>{retrying ? 'Đang thử lại với mô hình khác' : STEPS[stepIndex]}</span>
        <small>
          {retrying
            ? 'Mô hình trước gặp lỗi giữa chừng nên phần đã viết được bỏ đi. AI Tutor đang viết lại từ đầu.'
            : isTakingLonger
            ? 'Yêu cầu đang mất thêm thời gian để truy xuất và kiểm tra tài liệu môn học.'
            : 'AI Tutor đang chuẩn bị nội dung phù hợp với câu hỏi của bạn.'}
        </small>
        <div className="markdown-skeleton" aria-hidden="true">
          <span className="markdown-skeleton-line wide" />
          <span className="markdown-skeleton-line medium" />
          <span className="markdown-skeleton-line short" />
        </div>
      </div>
    </div>
  );
}

export default ChatLoadingSteps;
