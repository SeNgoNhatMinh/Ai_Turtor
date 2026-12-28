import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StudentTeachingRagPanel from '../../src/features/teacher/behaviors/StudentTeachingRagPanel';
import { teacherReviewApi } from '../../src/services/teacherReviewApi';
import { teachingBehaviorApi } from '../../src/services/teachingBehaviorApi';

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
  assessmentVersion: 2,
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
    teachingBehaviorApi.getStudentStrategies.mockResolvedValue({ strategies: [] });
    teacherReviewApi.getAdaptiveLearningReviews.mockResolvedValue([pendingReview]);
    teacherReviewApi.getAdaptiveStudentRoster.mockResolvedValue([rosterRow]);
  });

  it('shows the AI assessment once, without the old percentage scores', async () => {
    renderPanel();

    expect(await screen.findByText('Sinh viên hiểu tốt OOP và tự làm được bài tập.')).toBeInTheDocument();
    expect(screen.getByText('Đánh giá gần nhất của AI')).toBeInTheDocument();
    expect(screen.getAllByText('Thử thách').length).toBeGreaterThan(0);
    expect(screen.queryByText('Hiệu quả các cách giảng AI đã thử')).not.toBeInTheDocument();
    expect(screen.queryByText('Mức tổng hợp')).not.toBeInTheDocument();
    expect(screen.queryByText('88%')).not.toBeInTheDocument();
  });

  it('merges the AI knowledge gaps into the topics to reinforce without duplicates', async () => {
    renderPanel();

    await screen.findByText('Ưu tiên củng cố');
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

  it('puts the learning needs snapshot above the AI assessment', async () => {
    renderPanel();

    await screen.findByText('Sinh viên hiểu tốt OOP và tự làm được bài tập.');
    const headings = screen.getAllByRole('heading', { level: 5 }).map((node) => node.textContent);
    expect(headings.indexOf('Sinh viên đang cần hỗ trợ gì?'))
      .toBeLessThan(headings.indexOf('Đánh giá gần nhất của AI'));
    expect(headings.indexOf('Đánh giá gần nhất của AI')).toBeLessThan(headings.indexOf('Tình hình học tập'));
  });

  it('hides unused strategy statistics and reveals results only on demand', async () => {
    teachingBehaviorApi.getStudentStrategies.mockResolvedValue({ strategies: [
      { code: 'STEP', name: 'Giải thích từng bước', uses: 2, checks: 2, correct: 1 },
    ] });
    renderPanel();

    const toggle = await screen.findByText('Hiệu quả các cách giảng AI đã thử');
    const details = toggle.closest('details');
    expect(details).not.toHaveAttribute('open');
    fireEvent.click(toggle);
    expect(details).toHaveAttribute('open');
    expect(screen.getByText('1/2 câu đúng')).toBeInTheDocument();
  });

  it('keeps the strategy panel hidden until a student has actually answered a check', async () => {
    teachingBehaviorApi.getStudentStrategies.mockResolvedValue({ strategies: [
      { code: 'STEP', name: 'Giải thích từng bước', uses: 2, checks: 0, correct: 0 },
    ] });
    renderPanel();

    await screen.findByText('Đánh giá gần nhất của AI');
    await waitFor(() => expect(teachingBehaviorApi.getStudentStrategies).toHaveBeenCalled());
    expect(screen.queryByText('Hiệu quả các cách giảng AI đã thử')).not.toBeInTheDocument();
  });

  it('re-assesses an outdated review instead of showing its "no data" summary', async () => {
    const outdated = {
      ...pendingReview,
      assessmentVersion: undefined,
      summary: 'Bạn chưa cung cấp dữ liệu thực tế về các câu hỏi.',
    };
    teacherReviewApi.getAdaptiveLearningReviews.mockResolvedValue([outdated]);
    teacherReviewApi.retryAdaptiveLearningReview.mockResolvedValue({
      ...pendingReview, summary: 'Sai 3 câu kiểm tra về đa hình.',
    });
    renderPanel();

    expect(await screen.findByText('AI đang đánh giá lại với đầy đủ dữ liệu')).toBeInTheDocument();
    expect(screen.queryByText(/Bạn chưa cung cấp dữ liệu/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Đã đọc · Đồng ý' })).toBeDisabled();
    await waitFor(() => expect(teacherReviewApi.retryAdaptiveLearningReview).toHaveBeenCalledWith('rev-1'));
    expect(teacherReviewApi.retryAdaptiveLearningReview).toHaveBeenCalledTimes(1);
  });

  it('lays out the course summary as stats, short paragraphs, badges and a readable level history', async () => {
    teacherReviewApi.getStudentCourseSummary.mockResolvedValue({
      totalQuestions: 75, quizGiven: 20, quizAnswered: 11, quizCorrect: 2, quizWrong: 9, quizSkipped: 9,
      quizCorrectPercent: 18,
      aiSummary: 'Mức hiện tại là HIGH_SUPPORT và sinh viên còn yếu JSP.',
      trajectory: 'Gần đây sinh viên hỏi nhiều hơn.',
      strengths: ['Chủ động đặt câu hỏi'],
      knowledgeGaps: ['JSP directive'],
      teachingRecommendations: ['Cho bài tập JSP ngắn'],
      difficultConcepts: [{ concept: 'Cú pháp nào là JSP directive?', wrongCount: 1, skippedCount: 2 }],
      levelHistory: [
        { reviewId: 'r1', questionCount: 25, fromLevel: 'STANDARD', toLevel: 'HIGH_SUPPORT', status: 'APPROVED', triggerType: 'CYCLE_10', createdAt: '2026-10-29T06:28:00' },
        { reviewId: 'r2', questionCount: 30, fromLevel: 'HIGH_SUPPORT', toLevel: 'HIGH_SUPPORT', status: 'PENDING', triggerType: 'EARLY_REPEATED_MISTAKES', createdAt: '2026-10-30T16:20:00' },
      ],
      modelGenerated: true,
    });
    renderPanel();

    fireEvent.click(await screen.findByRole('button', { name: 'AI tóm tắt toàn bộ lịch sử' }));

    expect(await screen.findByText('Mức hiện tại là Hỗ trợ cao và sinh viên còn yếu JSP.')).toBeInTheDocument();
    expect(screen.getByText('Gần đây sinh viên hỏi nhiều hơn.')).toBeInTheDocument();
    expect(screen.getByText('11/20')).toBeInTheDocument();
    expect(screen.getByText('2 · 18%')).toBeInTheDocument();
    expect(screen.getByText('Cho bài tập JSP ngắn')).toBeInTheDocument();
    expect(screen.getByText('Sai 1')).toBeInTheDocument();
    expect(screen.getByText('Bỏ qua 2')).toBeInTheDocument();
    const history = screen.getAllByText(/^Sau \d+ câu$/).map((node) => node.textContent);
    expect(history).toEqual(['Sau 30 câu', 'Sau 25 câu']);
    expect(screen.getByText(/^Giữ/)).toBeInTheDocument();
    expect(screen.queryByText(/HIGH_SUPPORT/)).not.toBeInTheDocument();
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
