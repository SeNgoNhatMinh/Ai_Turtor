import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import AuditCell from '../../src/features/admin/overview/AuditCell';

describe('AuditCell', () => {
  it('shows only the time when no name was stored', () => {
    render(<AuditCell time="2026-06-25T23:24:00" />);
    expect(screen.getByText(/25\/06\/2026/)).toBeInTheDocument();
    expect(screen.queryByText(/Không ghi nhận/)).not.toBeInTheDocument();
  });

  it('shows the name with the time, or a dash when nothing is known', () => {
    const { rerender } = render(<AuditCell name="Admin Hai" time="2026-12-01T10:00:00" />);
    expect(screen.getByText('Admin Hai')).toBeInTheDocument();
    rerender(<AuditCell />);
    expect(screen.getByText('-')).toBeInTheDocument();
  });
});
