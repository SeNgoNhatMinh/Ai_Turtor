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

    fireEvent.click(screen.getByRole('radio', { name: /C\s*Trả lỗi 404/i }));
    // Picking an option only selects it; nothing is graded until the student submits.
    expect(onLockAnswer).not.toHaveBeenCalled();
    expect(screen.getByText('1/1 câu')).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Nộp đáp án' }));

    expect(await screen.findByText('Chưa đúng.')).toBeVisible();
    expect(screen.getByText(/Đáp án đúng là B/)).toBeVisible();
    expect(onLockAnswer).toHaveBeenCalledTimes(1);
  });

  it('stores the choice without revealing the answer before the quiz is finished', () => {
    render(
      <UnderstandingCheckQuiz
        revealGrade={false}
        quiz={{
          question: 'Spring xử lý tên view như thế nào?',
          options: [
            { key: 'A', text: 'Trả view trực tiếp' },
            { key: 'B', text: 'Gọi ViewResolver' },
          ],
          correctKey: 'B',
          explanation: 'ViewResolver phân giải tên view.',
        }}
      />,
    );

    fireEvent.click(screen.getByRole('radio', { name: /A\s*Trả view trực tiếp/i }));
    fireEvent.click(screen.getByRole('button', { name: 'Nộp đáp án' }));

    expect(screen.getByText(/Đã lưu lựa chọn A/)).toBeVisible();
    expect(screen.queryByText('Chưa đúng.')).toBeNull();
    expect(screen.queryByText(/ViewResolver phân giải/)).toBeNull();
    expect(screen.getByText('Đã nộp')).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Nộp đáp án' })).toBeNull();
  });

  it('lets the student change the choice until it is submitted', () => {
    const onLockAnswer = vi.fn();
    render(
      <UnderstandingCheckQuiz
        quiz={{
          question: 'Câu hỏi?',
          options: [{ key: 'A', text: 'Một' }, { key: 'B', text: 'Hai' }],
          correctKey: 'B',
        }}
        onLockAnswer={onLockAnswer}
      />,
    );

    const submit = screen.getByRole('button', { name: 'Nộp đáp án' });
    expect(submit).toBeDisabled();
    fireEvent.click(screen.getByRole('radio', { name: /A\s*Một/ }));
    fireEvent.click(screen.getByRole('radio', { name: /B\s*Hai/ }));
    expect(screen.getByRole('radio', { name: /B\s*Hai/ })).toHaveAttribute('aria-checked', 'true');
    expect(screen.getByRole('radio', { name: /A\s*Một/ })).toHaveAttribute('aria-checked', 'false');
    fireEvent.click(submit);
    expect(onLockAnswer).toHaveBeenCalledWith('B', expect.objectContaining({ isCorrect: true }));
  });
});
