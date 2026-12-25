import { fireEvent, render, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import Sidebar from '../../src/components/Sidebar';
import GuideNav from '../../src/components/navigation/GuideNav';
import { getNavigationForRole } from '../../src/config/navigation';

const Dot = () => null;

const navigation = [
  { key: 'home', group: 'Học tập', label: 'Trang chủ', shortLabel: 'Chủ', icon: Dot },
  { key: 'chat', group: 'Học tập', label: 'Trò chuyện AI Tutor', shortLabel: 'AI Tutor', icon: Dot },
  {
    key: 'accounts',
    group: 'Hệ thống',
    label: 'Tài khoản',
    icon: Dot,
    children: [
      { key: 'accounts-students', label: 'Sinh viên' },
      { key: 'accounts-teachers', label: 'Giảng viên' },
    ],
  },
  { key: 'feedback', group: 'Hệ thống', label: 'Góp ý', icon: Dot },
];

describe('GuideNav', () => {
  it('puts the first group at the top and folds later groups under a header', () => {
    const onNavigate = vi.fn();
    render(<GuideNav navigation={navigation} selectedKey="chat" onNavigate={onNavigate} />);

    const current = screen.getByRole('button', { name: 'Trò chuyện AI Tutor' });
    expect(current).toHaveAttribute('aria-current', 'page');

    const section = screen.getByRole('button', { name: 'Hệ thống' });
    expect(section).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('button', { name: 'Góp ý' })).toBeVisible();

    fireEvent.click(section);
    expect(section).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByRole('button', { name: 'Góp ý' })).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: 'Trang chủ' }));
    expect(onNavigate).toHaveBeenCalledWith('home');
  });

  it('opens the branch that holds the current page and keeps others closed', () => {
    const { rerender } = render(
      <GuideNav navigation={navigation} selectedKey="accounts-teachers" onNavigate={vi.fn()} />,
    );
    expect(screen.getByRole('button', { name: 'Tài khoản' })).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('button', { name: 'Giảng viên' })).toHaveAttribute('aria-current', 'page');

    rerender(<GuideNav navigation={navigation} selectedKey="home" onNavigate={vi.fn()} />);
    expect(screen.getByRole('button', { name: 'Tài khoản' })).toHaveAttribute('aria-expanded', 'false');
  });

  it('shows every match while searching, even in folds the user closed', () => {
    const { rerender } = render(
      <GuideNav navigation={navigation} selectedKey="home" onNavigate={vi.fn()} />,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Hệ thống' }));
    expect(screen.queryByRole('button', { name: 'Sinh viên' })).toBeNull();

    rerender(<GuideNav navigation={navigation} selectedKey="home" onNavigate={vi.fn()} expandAll />);
    expect(screen.getByRole('button', { name: 'Sinh viên' })).toBeVisible();
  });

  it('shows short labels in the mini guide but keeps full names for screen readers', () => {
    const onNavigate = vi.fn();
    render(<GuideNav navigation={navigation} selectedKey="accounts-students" onNavigate={onNavigate} mini />);

    const chat = screen.getByRole('button', { name: 'Trò chuyện AI Tutor' });
    expect(chat).toHaveTextContent('AI Tutor');
    expect(screen.getByRole('button', { name: 'Tài khoản' })).toHaveAttribute('aria-current', 'page');

    fireEvent.click(screen.getByRole('button', { name: 'Tài khoản' }));
    expect(onNavigate).toHaveBeenCalledWith('accounts-students');
  });
});

describe('Sidebar fold button', () => {
  it('folds the guide to the mini guide and back', () => {
    const onToggle = vi.fn();
    const { rerender } = render(
      <Sidebar activeRole="student" activeTab="student-chat" switchTab={vi.fn()} onToggle={onToggle} />,
    );
    const guide = screen.getByRole('complementary', { name: 'Thanh điều hướng chính' });
    expect(guide).toHaveClass('app-guide--full');

    const fold = within(guide).getByRole('button', { name: 'Thu gọn thanh điều hướng' });
    expect(fold).toHaveAttribute('aria-expanded', 'true');
    fireEvent.click(fold);
    expect(onToggle).toHaveBeenCalledTimes(1);

    rerender(
      <Sidebar activeRole="student" activeTab="student-chat" switchTab={vi.fn()} onToggle={onToggle} collapsed />,
    );
    expect(guide).toHaveClass('app-guide--mini');
    expect(within(guide).getByRole('button', { name: 'Mở rộng thanh điều hướng' }))
      .toHaveAttribute('aria-expanded', 'false');
  });

  it('gives every role a guide with a current page', () => {
    for (const [accountRole, role, tab] of [
      ['STUDENT', 'student', 'student-chat'],
      ['TEACHER', 'teacher', 'teacher-classes'],
      ['SENIOR_MENTOR', 'senior', 'senior-review'],
      ['ADMIN', 'admin', 'admin-dashboard'],
    ]) {
      expect(getNavigationForRole(accountRole).length).toBeGreaterThan(0);
      const { unmount } = render(
        <Sidebar accountRole={accountRole} activeRole={role} activeTab={tab} switchTab={vi.fn()} />,
      );
      const guide = screen.getByRole('complementary', { name: 'Thanh điều hướng chính' });
      expect(within(guide).getAllByRole('button').some((b) => b.getAttribute('aria-current') === 'page'))
        .toBe(true);
      unmount();
    }
  });
});
