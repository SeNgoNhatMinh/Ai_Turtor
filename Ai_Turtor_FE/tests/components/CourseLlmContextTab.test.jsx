import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import CourseLlmContextTab from '../../src/features/admin/academic/components/CourseLlmContextTab';
import { adminAcademicApi } from '../../src/services/adminAcademicApi';

vi.mock('../../src/services/adminAcademicApi', () => ({
  adminAcademicApi: {
    getCourseLlmContext: vi.fn(),
    saveCourseLlmContext: vi.fn(),
    resetCourseLlmContext: vi.fn(),
    testCourseScope: vi.fn(),
  },
}));

const courses = [{ courseId: 'OSG202', courseName: 'Operating Systems' }];
const draft = {
  courseId: 'OSG202', courseName: 'Operating Systems', saved: false,
  markdown: '# Ngữ cảnh môn OSG202 — Operating Systems\n\n## Ngoài phạm vi\n- Đời sống',
};

describe('CourseLlmContextTab', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    adminAcademicApi.getCourseLlmContext.mockResolvedValue(draft);
  });

  it('opens the first course with its generated draft, ready to save', async () => {
    render(<CourseLlmContextTab courses={courses} triggerToast={vi.fn()} />);

    expect(await screen.findByText('Bản nháp tự tạo từ syllabus · chưa lưu')).toBeInTheDocument();
    expect(adminAcademicApi.getCourseLlmContext).toHaveBeenCalledWith('OSG202');
    expect(screen.getByLabelText('Ngữ cảnh môn học (Markdown)')).toHaveValue(draft.markdown);
    expect(screen.getByRole('button', { name: /Lưu ngữ cảnh/ })).toBeEnabled();
    expect(screen.queryByText('Có thay đổi chưa lưu')).not.toBeInTheDocument();
  });

  it('saves the edited Markdown for the course', async () => {
    const triggerToast = vi.fn();
    const edited = `${draft.markdown}\n- "chim cánh cụt" = Linux`;
    adminAcademicApi.saveCourseLlmContext.mockResolvedValue({ ...draft, markdown: edited, saved: true, updatedBy: 'admin' });
    render(<CourseLlmContextTab courses={courses} triggerToast={triggerToast} />);

    const editor = await screen.findByLabelText('Ngữ cảnh môn học (Markdown)');
    await waitFor(() => expect(editor).toHaveValue(draft.markdown));
    fireEvent.change(editor, { target: { value: edited } });
    expect(screen.getByText('Có thay đổi chưa lưu')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Lưu ngữ cảnh/ }));

    await waitFor(() => expect(adminAcademicApi.saveCourseLlmContext).toHaveBeenCalledWith('OSG202', edited));
    expect(await screen.findByText(/Đã lưu bởi admin/)).toBeInTheDocument();
    expect(triggerToast).toHaveBeenCalledWith('Đã lưu ngữ cảnh AI cho môn OSG202.');
  });

  it('shows how the AI reads a typed question', async () => {
    adminAcademicApi.testCourseScope.mockResolvedValue({
      verdict: 'IN_COURSE', interpretedQuestion: 'Linux là gì?', reason: 'Biệt danh của Linux',
      studentMessage: 'Có phải bạn đang muốn hỏi về Linux không?',
    });
    render(<CourseLlmContextTab courses={courses} triggerToast={vi.fn()} />);
    await screen.findByText('Bản nháp tự tạo từ syllabus · chưa lưu');

    fireEvent.change(screen.getByLabelText('Câu hỏi thử'), { target: { value: 'chim cánh cụt là gì?' } });
    fireEvent.click(screen.getByRole('button', { name: /Kiểm tra/ }));

    expect(await screen.findByText('Thuộc môn học')).toBeInTheDocument();
    expect(screen.getByText('Linux là gì?')).toBeInTheDocument();
    expect(screen.getByText('Có phải bạn đang muốn hỏi về Linux không?')).toBeInTheDocument();
    expect(adminAcademicApi.testCourseScope).toHaveBeenCalledWith('OSG202', 'chim cánh cụt là gì?');
  });

  it('labels an off-course question as refused', async () => {
    adminAcademicApi.testCourseScope.mockResolvedValue({ verdict: 'OUT_OF_SCOPE', reason: 'Không liên quan' });
    render(<CourseLlmContextTab courses={courses} triggerToast={vi.fn()} />);
    await screen.findByText('Bản nháp tự tạo từ syllabus · chưa lưu');

    fireEvent.change(screen.getByLabelText('Câu hỏi thử'), { target: { value: 'cá koi là gì' } });
    fireEvent.click(screen.getByRole('button', { name: /Kiểm tra/ }));

    expect(await screen.findByText('Ngoài phạm vi · AI từ chối ngay')).toBeInTheDocument();
  });
});
