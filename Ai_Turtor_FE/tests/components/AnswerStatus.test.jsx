import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import ChatMessageList from '../../src/features/student/chat/components/ChatMessageList';
import AnswerActionBar from '../../src/features/student/chat/components/AnswerActionBar';
import AnswerEvidence from '../../src/features/student/chat/components/AnswerEvidence';
import { PARTIAL_ANSWER_NOTICE } from '../../src/utils/answerStatus';
import { buildAnsweredTurn } from '../../src/features/student/chat/chatTurnBuilders';
import { pairMessages } from '../../src/services/normalizers';

vi.mock('../../src/components/AiAnswer', () => ({
  default: ({ markdown }) => <div>{markdown}</div>,
}));

const feedback = {
  isFeedbackSubmitting: false,
  feedbackOpenIndex: null,
  feedbackPanelMode: '',
  feedbackAction: '',
  feedbackText: '',
  setFeedbackText: vi.fn(),
  submitQuickReview: vi.fn(),
  toggleRatingPanel: vi.fn(),
  selectStarRating: vi.fn(),
  openFeedbackForm: vi.fn(),
  closeFeedbackForm: vi.fn(),
  submitFeedback: vi.fn(),
};

const baseProps = {
  activeSessionId: 'conversation-1',
  activeSessionMaxTurnsReached: false,
  canChat: true,
  classId: 'SE1832',
  courseId: 'PRJ301',
  currentUser: { email: 'student@example.com' },
  feedback,
  highlightedMessageKey: '',
  isAiLoading: false,
  materialSourceMap: {},
  messagesEndRef: { current: null },
  pinnedMessageIdSet: new Set(),
  pinningMessageId: '',
  studentName: 'Student',
  togglePinnedMessage: vi.fn(),
  userId: 'student-1',
};

const lesson = (answerStatus) => ({
  id: 'turn-1',
  question: 'Servlet là gì?',
  answer: 'Servlet là lớp Java xử lý HTTP request trong web container.',
  answerStatus,
  sources: ['Professional_Java.pdf'],
});

describe('answer status in the student chat', () => {
  it('ends a shortened lesson with one quiet line and keeps the mentor action', () => {
    render(<ChatMessageList {...baseProps} messages={[lesson('PARTIAL')]} />);

    expect(screen.getByRole('note')).toHaveTextContent(PARTIAL_ANSWER_NOTICE);
    expect(screen.getByRole('button', { name: 'Gửi mentor xem xét' })).toBeVisible();
    expect(screen.queryByText(/C\d|E\d|"units"/)).not.toBeInTheDocument();
  });

  it('shows no notice for a fully verified lesson or an older message without a status', () => {
    const { rerender } = render(<ChatMessageList {...baseProps} messages={[lesson('VERIFIED')]} />);
    expect(screen.queryByText(PARTIAL_ANSWER_NOTICE)).not.toBeInTheDocument();

    rerender(<ChatMessageList {...baseProps} messages={[lesson(undefined)]} />);
    expect(screen.queryByText(PARTIAL_ANSWER_NOTICE)).not.toBeInTheDocument();
  });

  it('shows source roadmap units as study actions without claiming the chapter is learned', async () => {
    const onStudySuggestion = vi.fn();
    render(<ChatMessageList {...baseProps} onStudySuggestion={onStudySuggestion} messages={[{
      ...lesson('ROADMAP'),
      answer: 'Chương này học theo thứ tự:\n- Bài 1: Using Arrays\n- Bài 2: Linked Lists\nChương chưa hoàn thành.',
    }]} />);

    expect(await screen.findByText('Lộ trình học theo tài liệu')).toBeVisible();
    expect(screen.queryByText(PARTIAL_ANSWER_NOTICE)).not.toBeInTheDocument();
    fireEvent.click(screen.getAllByRole('button', { name: 'Học ngay' })[0]);
    expect(onStudySuggestion).toHaveBeenCalledWith(expect.objectContaining({
      suggestionText: 'Bắt đầu bài 1: Using Arrays',
    }));
  });

  it('treats a reloaded lesson withheld by a failed check as an unfinished turn, whatever its text', () => {
    const { rerender } = render(<ChatMessageList {...baseProps} messages={[{
      ...lesson('VERIFICATION_UNAVAILABLE'),
      answer: 'Một thông báo mới chưa có trong danh sách mẫu.',
    }]} />);

    expect(screen.getByText('Mình chưa soạn xong lượt này.')).toBeVisible();
    expect(screen.queryByText(PARTIAL_ANSWER_NOTICE)).not.toBeInTheDocument();

    rerender(<ChatMessageList {...baseProps} messages={[lesson('INCOMPLETE')]} />);
    expect(screen.getByText('Mình chưa soạn xong lượt này.')).toBeVisible();
  });

  it('lets the status, not the wording, decide whether the material backs the answer', () => {
    const { rerender } = render(
      <AnswerEvidence message={{
        mode: 'RAG',
        answerStatus: 'VERIFIED',
        answer: 'Tài liệu không đề cập tới JSF, nhưng Servlet xử lý HTTP request.',
        sources: ['Professional_Java.pdf'],
      }} />,
    );
    expect(screen.getByRole('button', { name: /xem nguồn tham khảo/i })).toBeVisible();

    rerender(
      <AnswerEvidence message={{
        mode: 'RAG',
        answerStatus: 'INSUFFICIENT_MATERIAL',
        answer: 'Câu hỏi đã được chuyển cho giảng viên.',
        sources: ['Professional_Java.pdf'],
      }} />,
    );
    expect(screen.queryByRole('button', { name: /nguồn tham khảo/i })).not.toBeInTheDocument();
  });

  it('offers review for material that does not cover the question, whatever the wording', () => {
    const onAction = vi.fn();
    render(<AnswerActionBar
      message={{ question: 'JSF là gì?', answerStatus: 'INSUFFICIENT_MATERIAL', answer: 'Mình sẽ nhờ giảng viên.' }}
      onAction={onAction}
    />);

    fireEvent.click(screen.getByRole('button', { name: 'Gửi xem xét' }));
    expect(onAction).toHaveBeenCalledWith(expect.objectContaining({ type: 'mentor' }));
  });

  it('keeps the status of a live reply and of a reloaded message', () => {
    const turn = buildAnsweredTurn({
      text: 'Servlet là gì?',
      requestContext: {},
      requestedMode: 'RAG',
      data: { answer: 'Servlet là...', answerStatus: 'PARTIAL', outcome: 'ANSWERED' },
      conversationId: 'conversation-1',
    });
    expect(turn.answerStatus).toBe('PARTIAL');
    expect(turn.aiServiceError).toBe(false);

    const [reloaded, older] = pairMessages([
      { id: 'q1', role: 'STUDENT', content: 'Servlet là gì?' },
      { id: 'a1', role: 'ASSISTANT', content: 'Servlet là...', answerStatus: 'PARTIAL' },
      { id: 'q2', role: 'STUDENT', content: 'JSP là gì?' },
      { id: 'a2', role: 'ASSISTANT', content: 'JSP là...' },
    ]);
    expect(reloaded.answerStatus).toBe('PARTIAL');
    expect(older.answerStatus).toBeNull();
  });

  it('marks a live reply whose check failed as unavailable even before the text is matched', () => {
    const turn = buildAnsweredTurn({
      text: 'Servlet là gì?',
      requestContext: {},
      requestedMode: 'RAG',
      data: { answer: 'Một thông báo mới chưa có trong danh sách mẫu.', answerStatus: 'VERIFICATION_UNAVAILABLE' },
      conversationId: 'conversation-1',
    });
    expect(turn.aiServiceError).toBe(true);
    expect(turn.retryable).toBe(true);
  });
});
