import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import TeachingStrategyBadge from '../../src/features/student/chat/components/TeachingStrategyBadge';

function renderBadge(strategy) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <TeachingStrategyBadge strategy={strategy} studentId="student-1" courseId="PRJ301" />
    </QueryClientProvider>,
  );
}

describe('TeachingStrategyBadge', () => {
  it('names the applied strategy', () => {
    renderBadge({ code: 'STEP_BY_STEP', name: 'Từng bước', reason: 'Đang thử', exploring: true });
    const chip = screen.getByRole('button', { name: /Cách giảng: Từng bước/ });
    expect(chip.className).toContain('is-exploring');
    expect(chip.textContent).toContain('đang thử');
  });

  it('still shows a chip when no strategy was applied', () => {
    renderBadge(null);
    const chip = screen.getByRole('button', { name: /Cách giảng: Chưa áp dụng/ });
    expect(chip.className).toContain('is-pending');
    expect(chip.textContent).toContain('chờ dữ liệu');
  });
});
