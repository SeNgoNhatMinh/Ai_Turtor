import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import AnswerEvidence from '../../src/features/student/chat/components/AnswerEvidence';

const message = {
  mode: 'RAG',
  confidence: 0.82,
  answer: 'Servlet là thành phần Java chạy trên server để xử lý request.',
  sources: [],
  sourceEvidence: [{
    courseId: 'PRJ301',
    materialId: 'mat-1',
    materialTitle: 'PRJ301 Slide.pdf',
    pageStart: 12,
    excerpt: 'Servlet là một lớp Java chạy trong web container và xử lý các yêu cầu HTTP từ client.',
  }],
};

describe('AnswerEvidence', () => {
  it('opens the cited material at the cited page when its name is clicked', () => {
    const onOpenSource = vi.fn();
    render(<AnswerEvidence message={message} onOpenSource={onOpenSource} />);

    fireEvent.click(screen.getByRole('button', { name: /Nguồn tham khảo/ }));
    fireEvent.click(screen.getByTitle('Mở tài liệu tại trang 12'));

    expect(onOpenSource).toHaveBeenCalledWith('mat-1', expect.any(String), 12);
  });

  it('does not pass an estimated page', () => {
    const onOpenSource = vi.fn();
    render(<AnswerEvidence
      message={{ ...message, sourceEvidence: [{ ...message.sourceEvidence[0], pageEstimated: true }] }}
      onOpenSource={onOpenSource}
    />);

    fireEvent.click(screen.getByRole('button', { name: /Nguồn tham khảo/ }));
    fireEvent.click(screen.getByTitle('Mở tài liệu trong tab mới'));

    expect(onOpenSource).toHaveBeenCalledWith('mat-1', expect.any(String), null);
  });

  it('does not link approved knowledge or teaching notes, which have no PDF', () => {
    render(<AnswerEvidence
      message={{
        ...message,
        sourceEvidence: [
          { ...message.sourceEvidence[0], sourceKind: 'SENIOR_APPROVED_KNOWLEDGE', materialTitle: 'Senior-approved knowledge: Servlet' },
          { ...message.sourceEvidence[0], sourceKind: 'GOLD_QA_TEACHING_NOTE', materialTitle: 'Ghi chú giảng dạy', excerpt: 'Ghi chú: nhắc sinh viên phân biệt doGet và doPost khi xử lý form HTML trong servlet.' },
        ],
      }}
      onOpenSource={vi.fn()}
    />);

    fireEvent.click(screen.getByRole('button', { name: /Nguồn tham khảo/ }));

    expect(screen.queryByTitle(/Mở tài liệu/)).not.toBeInTheDocument();
  });
});
