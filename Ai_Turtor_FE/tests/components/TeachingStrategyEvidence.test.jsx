import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { TeachingStrategyEvidence } from '../../src/features/student/chat/components/TeachingStrategyBadge';

const summary = {
  strategies: [
    { code: 'STEP_BY_STEP', name: 'Giải thích từng bước', uses: 1, checks: 0, correct: 0, successPercent: null },
    { code: 'VISUAL', name: 'Ví dụ trực quan', uses: 0, checks: 0, correct: 0, successPercent: null },
    { code: 'COMPARE', name: 'So sánh khái niệm', uses: 3, checks: 2, correct: 1, successPercent: 50 },
  ],
};

describe('TeachingStrategyEvidence', () => {
  it('tells a used-but-unchecked strategy apart from one never used', () => {
    render(<TeachingStrategyEvidence summary={summary} currentCode="STEP_BY_STEP" />);

    expect(screen.getByText('Chờ kiểm tra')).toBeInTheDocument();
    expect(screen.getByText('đã dùng 1 lần')).toBeInTheDocument();
    expect(screen.getByText('Chưa dùng')).toBeInTheDocument();
    expect(screen.getByText('1/2 câu đúng')).toBeInTheDocument();
  });

  it('asks the student to answer the check only in the student view', () => {
    const waiting = { strategies: summary.strategies.slice(0, 2) };
    const { rerender } = render(<TeachingStrategyEvidence summary={waiting} />);
    expect(screen.queryByText(/Trả lời câu “Kiểm tra hiểu”/)).not.toBeInTheDocument();

    rerender(<TeachingStrategyEvidence summary={waiting} showStudentHint />);
    expect(screen.getByText(/Trả lời câu “Kiểm tra hiểu”/)).toBeInTheDocument();
  });
});
