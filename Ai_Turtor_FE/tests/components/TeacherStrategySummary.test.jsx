import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import TeacherStrategySummary from '../../src/features/teacher/behaviors/TeacherStrategySummary';

describe('TeacherStrategySummary', () => {
  it('does not depict unused strategies as ineffective', () => {
    render(<TeacherStrategySummary summary={{ strategies: [
      { code: 'STEP', name: 'Giải thích từng bước', uses: 0, checks: 0, correct: 0 },
      { code: 'VISUAL', name: 'Ví dụ trực quan', uses: 0, checks: 0, correct: 0 },
    ] }} />);

    expect(screen.getByText('Chưa đủ căn cứ để chọn cách giảng hiệu quả nhất')).toBeInTheDocument();
    expect(screen.getByText('2 cách giảng chưa được thử; chưa thể đánh giá hiệu quả.')).toBeInTheDocument();
    expect(screen.queryByText('0/0 câu đúng')).not.toBeInTheDocument();
  });

  it('shows observed counts and distinguishes a tested winner from a waiting approach', () => {
    render(<TeacherStrategySummary summary={{
      bestCode: 'STEP',
      strategies: [
        { code: 'STEP', name: 'Giải thích từng bước', uses: 4, checks: 3, correct: 2 },
        { code: 'VISUAL', name: 'Ví dụ trực quan', uses: 1, checks: 0, correct: 0 },
      ],
    }} />);

    expect(screen.getByText('Đang ưu tiên: Giải thích từng bước')).toBeInTheDocument();
    expect(screen.getByText('3 lượt kiểm tra · 1 cách đã có kết quả')).toBeInTheDocument();
    expect(screen.getByText('2/3 câu đúng')).toBeInTheDocument();
    expect(screen.getByText(/Đã áp dụng, đang chờ sinh viên làm kiểm tra: Ví dụ trực quan/)).toBeInTheDocument();
  });

  it('does not call a 0/3 approach effective even when an older API flags it best', () => {
    render(<TeacherStrategySummary summary={{
      bestCode: 'STEP',
      strategies: [{ code: 'STEP', name: 'Giải thích từng bước', uses: 3, checks: 3, correct: 0 }],
    }} />);

    expect(screen.getByText('Chưa đủ căn cứ để chọn cách giảng hiệu quả nhất')).toBeInTheDocument();
    expect(screen.getByText('0/3 câu đúng')).toBeInTheDocument();
  });
});
