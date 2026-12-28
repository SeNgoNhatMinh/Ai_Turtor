import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import StudentLearningSnapshot from '../../src/features/teacher/behaviors/StudentLearningSnapshot';

describe('StudentLearningSnapshot', () => {
  it('shows current support and graded checks with an explicit review scope', () => {
    render(<StudentLearningSnapshot
      aiReview={{
        rosterRow: { currentSupportLevel: 'HIGH_SUPPORT', totalQuestions: 17 },
        review: {
          assessmentVersion: 2, status: 'PENDING', suggestedSupportLevel: 'STANDARD',
          evidence: [
            { kind: 'QUIZ_CORRECT' }, { kind: 'QUIZ_WRONG' },
            { kind: 'STUDENT_QUESTION' }, { kind: 'STUDENT_ANSWER', correct: null },
          ],
        },
      }}
      improveTopics={['Đa hình']}
    />);

    expect(screen.getByText('Hỗ trợ nhiều')).toBeInTheDocument();
    expect(screen.getByText('17')).toBeInTheDocument();
    expect(screen.getByText('1/2 câu đúng')).toBeInTheDocument();
    expect(screen.getByText('Đa hình')).toBeInTheDocument();
    expect(screen.getByText(/Kết quả kiểm tra ở đây chỉ thuộc kỳ đánh giá gần nhất/)).toBeInTheDocument();
  });

  it('does not turn missing or outdated evidence into a zero score', () => {
    render(<StudentLearningSnapshot aiReview={{
      rosterRow: { currentSupportLevel: 'STANDARD', totalQuestions: 3 },
      review: { assessmentVersion: 1, evidence: [{ kind: 'QUIZ_WRONG' }] },
    }} />);

    expect(screen.getByText('Chưa có kết quả chấm')).toBeInTheDocument();
    expect(screen.getByText('Chưa đủ bằng chứng để xác định chủ đề cần củng cố.')).toBeInTheDocument();
    expect(screen.queryByText('0/1 câu đúng')).not.toBeInTheDocument();
  });

  it('shows actual strengths and wrong questions without counting unanswered checks', () => {
    render(<StudentLearningSnapshot aiReview={{
      rosterRow: { currentSupportLevel: 'STANDARD', totalQuestions: 8 },
      review: {
        assessmentVersion: 2,
        status: 'APPROVED',
        strengths: ['Tự giải thích được vòng lặp'],
        evidence: [
          { kind: 'STUDENT_ANSWER', correct: false, quizQuestion: 'Khi nào vòng lặp dừng?' },
          { kind: 'STUDENT_ANSWER', correct: true, quizQuestion: 'Biến đếm tăng ra sao?' },
          { kind: 'STUDENT_ANSWER', correct: null, quizQuestion: 'Câu chưa trả lời' },
        ],
      },
    }} improveTopics={['Điều kiện dừng', 'Điều kiện dừng']} />);

    expect(screen.getByText('1/2 câu đúng')).toBeInTheDocument();
    expect(screen.getByText('1 chủ đề')).toBeInTheDocument();
    expect(screen.getByText('Tự giải thích được vòng lặp')).toBeInTheDocument();
    expect(screen.getByText('Khi nào vòng lặp dừng?')).toBeInTheDocument();
    expect(screen.queryByText('Câu chưa trả lời')).not.toBeInTheDocument();
  });
});
