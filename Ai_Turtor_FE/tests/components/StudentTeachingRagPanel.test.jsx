import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StudentTeachingRagPanel from '../../src/features/teacher/behaviors/StudentTeachingRagPanel';
import { teacherReviewApi } from '../../src/services/teacherReviewApi';

vi.mock('../../src/services/teacherReviewApi', () => ({
  teacherReviewApi: {
    getAdaptiveLearningReviews: vi.fn(),
    getAdaptiveStudentRoster: vi.fn(),
    decideAdaptiveLearningReview: vi.fn(),
    retryAdaptiveLearningReview: vi.fn(),
    getStudentCourseSummary: vi.fn(),
  },
}));

vi.mock('../../src/services/teachingBehaviorApi', () => ({
  teachingBehaviorApi: {
    getStudentBehaviors: vi.fn(async () => ({ personal: [], pinned: [], blocked: [] })),
    getStudentStrategies: vi.fn(async () => ({ strategies: [] })),
  },
}));

vi.mock('../../src/features/realtime/realtimeContext', () => ({
  useRealtimeEvent: vi.fn(),
}));

const rosterRow = {
  studentId: 'student-1',
  courseId: 'PRO192',
  classId: 'SE1833',
  totalQuestions: 10,
  questionsInCurrentCycle: 0,
  cycleSize: 5,
  labeled: true,
  latestReviewId: 'rev-1',
  currentSupportLevel: 'STANDARD',
};

const pendingReview = {
  id: 'rev-1',
  studentId: 'student-1',
  courseId: 'PRO192',
  classId: 'SE1833',
  questionCount: 10,
  status: 'PENDING',
  currentSupportLevel: 'STANDARD',
  suggestedSupportLevel: 'CHALLENGE',
  overallPercent: 88,
  knowledgePercent: 85,
  summary: 'Sinh viên hiểu tốt OOP và tự làm được bài tập.',
  strengths: ['Nắm vững đóng gói'],
  knowledgeGaps: ['Đa hình'],
  evidence: [{
    messageId: 'm-1', role: 'STUDENT', kind: 'STUDENT_QUESTION',
    content: 'Em đã tự viết lớp Student có thuộc tính private và getter.',
  }],
  createdAt: '2026-10-20T09:30:00',
};

function renderPanel(props = {}) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <StudentTeachingRagPanel
        studentId="student-1"
        courseId="PRO192"
        classId="SE1833"
        improveTopics={['đa hình', 'Interface']}
        triggerToast={vi.fn()}
        {...props}
      />
    </QueryClientProvider>,
  );
}

describe('StudentTeachingRagPanel with the AI review merged in', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    teacherReviewApi.getAdaptiveLearningReviews.mockResolvedValue([pendingReview]);
    teacherReviewApi.getAdaptiveStudentRoster.mockResolvedValue([rosterRow]);
  });

  it('shows the AI assessment once, without the old percentage scores', async () => {
    renderPanel();

    expect(await screen.findByText('Sinh viên hiểu tốt OOP và tự làm được bài tập.')).toBeInTheDocument();
    expect(screen.getByText('Đánh giá gần nhất của AI')).toBeInTheDocument();
    expect(screen.getByText('Thử thách')).toBeInTheDocument();
    expect(screen.getByText('Cách giảng hiệu quả với sinh viên này')).toBeInTheDocument();
    expect(screen.queryByText('Mức tổng hợp')).not.toBeInTheDocument();
    expect(screen.queryByText('88%')).not.toBeInTheDocument();
  });

  it('merges the AI knowledge gaps into the topics to reinforce without duplicates', async () => {
    renderPanel();

    await screen.findByText('Chủ đề cần củng cố');
    const items = screen.getAllByText(/^(Đa hình|đa hình|Interface)$/);
    expect(items.map((node) => node.textContent)).toEqual(['Đa hình', 'Interface']);
  });

  it('sends only the support-level decision, keeping the strategies the AI already applies', async () => {
    teacherReviewApi.decideAdaptiveLearningReview.mockResolvedValue({ ...pendingReview, status: 'APPROVED' });
    renderPanel();

    fireEvent.click(await screen.findByRole('button', { name: 'Đã đọc · Đồng ý' }));

    await waitFor(() => expect(teacherReviewApi.decideAdaptiveLearningReview).toHaveBeenCalledWith('rev-1', {
      decision: 'APPROVE',
      teacherFeedback: '',
      supportLevel: 'CHALLENGE',
    }));
  });

  it('keeps the evidence folded until the teacher opens it', async () => {
    renderPanel();

    const toggle = await screen.findByRole('button', { name: /Xem bằng chứng \(1 mục · 0 câu sai\)/ });
    expect(screen.queryByText(/Em đã tự viết lớp Student/)).not.toBeInTheDocument();
    fireEvent.click(toggle);
    expect(screen.getByText(/Em đã tự viết lớp Student/)).toBeInTheDocument();
  });

  it('explains the review cycle when the AI has not assessed the student yet', async () => {
    teacherReviewApi.getAdaptiveLearningReviews.mockResolvedValue([]);
    teacherReviewApi.getAdaptiveStudentRoster.mockResolvedValue([{
      ...rosterRow, labeled: false, latestReviewId: null, totalQuestions: 3, questionsInCurrentCycle: 3,
    }]);
    renderPanel();

    expect(await screen.findByText(/AI chưa đánh giá sinh viên này/)).toBeInTheDocument();
    expect(screen.getByText(/chu kỳ hiện tại 3\/5/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Đã đọc/ })).not.toBeInTheDocument();
  });
});
