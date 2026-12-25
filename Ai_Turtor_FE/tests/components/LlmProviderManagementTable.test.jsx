import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import LlmProviderManagementTable from '../../src/features/admin/ai-logs/components/LlmProviderManagementTable';
import { formatProviderUpdatedBy } from '../../src/features/admin/ai-logs/components/providerDisplay';

const provider = {
  providerId: 'groq-1',
  family: 'groq',
  label: 'Groq 1',
  envModel: 'llama-env',
  effectiveModel: 'llama-env',
  envEnabled: true,
  effectiveEnabled: true,
  adminDeleted: false,
  adminEnabledOverride: null,
  adminModelOverride: null,
  apiKeyConfigured: true,
  baseUrl: 'https://api.groq.com/openai/v1',
  timeoutSeconds: 60,
};

const defaultProps = {
  providers: [provider],
  loading: false,
  mutationKey: '',
  onUpdate: vi.fn(),
  onSetEnabled: vi.fn(),
  onDelete: vi.fn(),
  onRestore: vi.fn(),
  onReload: vi.fn(),
};

describe('LlmProviderManagementTable', () => {
  it('renders the effective backend state and configuration source', () => {
    render(<LlmProviderManagementTable {...defaultProps} />);

    expect(screen.getByText('Groq 1')).toBeInTheDocument();
    expect(screen.getByText('llama-env')).toBeInTheDocument();
    expect(screen.getByText('Từ biến môi trường')).toBeInTheDocument();
    expect(screen.getByText('Đang hoạt động')).toBeInTheDocument();
  });

  it('shows runtime counters in the same row as the provider settings', () => {
    render(
      <LlmProviderManagementTable
        {...defaultProps}
        runtimeStats={[{
          provider: 'groq-1',
          attempts: 12,
          successes: 9,
          quotaFailures: 3,
          skippedDuringCooldown: 2,
          coolingDown: true,
        }]}
      />,
    );

    expect(screen.getByText('12 lần gọi · 9 thành công')).toBeInTheDocument();
    expect(screen.getByText('Lỗi quota: 3')).toBeInTheDocument();
    expect(screen.getByText('Đang nghỉ')).toBeInTheDocument();
    expect(screen.getByText('Bỏ qua do cooldown: 2')).toBeInTheDocument();
  });

  it('says when a provider has no calls yet', () => {
    render(<LlmProviderManagementTable {...defaultProps} runtimeStats={[]} />);
    expect(screen.getByText('Chưa có lần gọi')).toBeInTheDocument();
  });

  it('shows a short admin label instead of the raw updatedBy UUID', () => {
    const adminId = '52689fa4-7397-41fb-9650-35a1b2c3d672';
    render(
      <LlmProviderManagementTable
        {...defaultProps}
        providers={[{ ...provider, updatedAt: '2026-08-31T19:31:17', updatedBy: adminId }]}
      />,
    );

    const label = screen.getByText('Admin #52689fa4');
    expect(label).toHaveClass('admin-provider-updated-by');
    expect(screen.queryByText(adminId)).not.toBeInTheDocument();
  });

  it('formats updatedBy values for the provider table', () => {
    expect(formatProviderUpdatedBy('52689fa4-7397-41fb-9650-35a1b2c3d672')).toBe('Admin #52689fa4');
    expect(formatProviderUpdatedBy('')).toBe('Admin');
    expect(formatProviderUpdatedBy(null)).toBe('Admin');
    expect(formatProviderUpdatedBy('system')).toBe('system');
  });

  it('submits an explicit model override through the edit action', async () => {
    const onUpdate = vi.fn().mockResolvedValue(true);
    render(<LlmProviderManagementTable {...defaultProps} onUpdate={onUpdate} />);

    fireEvent.click(screen.getByRole('button', { name: 'Thao tác với Groq 1' }));
    fireEvent.click(await screen.findByText('Chỉnh cấu hình'));
    fireEvent.change(screen.getByLabelText('Model override'), { target: { value: 'llama-admin' } });
    fireEvent.click(screen.getByRole('button', { name: 'Lưu và reload' }));

    await waitFor(() => expect(onUpdate).toHaveBeenCalledWith('groq-1', {
      enabled: true,
      model: 'llama-admin',
    }));
  });
});
