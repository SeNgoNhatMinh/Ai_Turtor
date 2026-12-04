import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import UnderstandingCheckQuiz from '../../src/features/student/chat/components/UnderstandingCheckQuiz';

describe('UnderstandingCheckQuiz', () => {
  it('waits for the backend grade before revealing the answer', async () => {
    const onLockAnswer = vi.fn().mockResolvedValue({
      status: 'INCORRECT',
      attemptId: 'attempt-1',
      messageId: 'assistant-1',
      correct: false,
      correctKey: 'B',
      explanation: 'ViewResolver phân giải tên view.',
    });

    render(
      <UnderstandingCheckQuiz
        attemptId="assistant-1"
        quiz={{
          question: 'Spring xử lý tên view như thế nào?',
          options: [
            { key: 'A', text: 'Trả view trực tiếp' },
            { key: 'B', text: 'Gọi ViewResolver' },
            { key: 'C', text: 'Trả lỗi 404' },
          ],
          correctKey: '',
          explanation: '',
        }}
        onLockAnswer={onLockAnswer}
      />,
    );

    // One click locks the choice and shows the result right away.
    fireEvent.click(screen.getByRole('radio', { name: /C\s*Trả lỗi 404/i }));

    expect(await screen.findByText('Chưa đúng.')).toBeVisible();
    expect(screen.getByText(/Đáp án đúng là B/)).toBeVisible();
    expect(onLockAnswer).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('button', { name: 'Nộp đáp án' })).toBeNull();
  });

  it('reveals the answer as soon as an option is clicked and locks the choice', () => {
    const onLockAnswer = vi.fn();
    render(
      <UnderstandingCheckQuiz
        quiz={{
          question: 'Câu hỏi?',
          options: [{ key: 'A', text: 'Một' }, { key: 'B', text: 'Hai' }],
          correctKey: 'B',
          explanation: 'Vì là hai.',
        }}
        onLockAnswer={onLockAnswer}
      />,
    );

    fireEvent.click(screen.getByRole('radio', { name: /A\s*Một/ }));
    expect(onLockAnswer).toHaveBeenCalledWith('A', expect.objectContaining({ isCorrect: false }));
    expect(screen.getByText('Chưa đúng.')).toBeVisible();
    expect(screen.getByText('Vì là hai.')).toBeVisible();
    expect(screen.getByText('Đã trả lời')).toBeVisible();
    expect(screen.getByRole('radio', { name: /B\s*Hai/ })).toBeDisabled();
    fireEvent.click(screen.getByRole('radio', { name: /B\s*Hai/ }));
    expect(onLockAnswer).toHaveBeenCalledTimes(1);
  });
});
