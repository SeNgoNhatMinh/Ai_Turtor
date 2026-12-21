import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import AdminLearningStatisticsPage from '../../src/features/learning-statistics/AdminLearningStatisticsPage';
import { learningStatisticsApi } from '../../src/services/learningStatisticsApi';

vi.mock('../../src/services/learningStatisticsApi', () => ({
  learningStatisticsApi: {
    overview: vi.fn(), insights: vi.fn(), courses: vi.fn(), course: vi.fn(), students: vi.fn(), student: vi.fn(),
    teachers: vi.fn(), seniors: vi.fn(),
  },
}));

vi.mock('../../src/services/adminManagementApi', () => ({
  semestersApi: { list: vi.fn().mockResolvedValue([]) },
}));

const distribution = (n, mean, sd, median, q1, q3) => ({
  n, mean, sd, median, q1, q3, min: q1, max: q3, p90: q3,
});

const insights = {
  range: { from: null, to: null },
  population: {
    studentCount: 40, enrolledCount: 38, activeStudentCount: 10, returningStudentCount: 4, questionCount: 120, sessionCount: 30,
  },
  daily: [
    { date: '2026-12-01', questions: 70, activeStudents: 8, sessions: 20, aiRequests: 60, aiAnswered: 54, escalations: 3 },
    { date: '2026-12-03', questions: 50, activeStudents: 6, sessions: 10, aiRequests: 40, aiAnswered: 36, escalations: 2 },
  ],
  weekly: [],
  ai: {
    requestCount: 100,
    answeredCount: 90,
    byStatus: { SUCCESS: 80, PARTIAL: 5, SKIPPED: 5, INCOMPLETE: 6, TIMED_OUT: 2, FAILED: 2 },
    responseSeconds: distribution(90, 9.2, 4.1, 8, 6, 11),
  },
  escalations: { total: 5, waiting: 2, inChat: 1, resolved: 2, cancelled: 0 },
  ratings: {
    reviewCount: 3, stars: distribution(3, 4, 1, 4, 3.5, 4.5), byStars: { 1: 0, 2: 0, 3: 1, 4: 1, 5: 1 },
    helpfulYes: 2, helpfulAnswered: 3, accurateYes: 1, accurateAnswered: 1,
  },
  progress: {
    pairCount: 6,
    improved: 3,
    same: 2,
    declined: 1,
    transitions: {
      HIGH_SUPPORT: { HIGH_SUPPORT: 1, STANDARD: 2, CHALLENGE: 0 },
      STANDARD: { HIGH_SUPPORT: 1, STANDARD: 1, CHALLENGE: 1 },
      CHALLENGE: { HIGH_SUPPORT: 0, STANDARD: 0, CHALLENGE: 0 },
    },
    currentLevels: { HIGH_SUPPORT: 3, STANDARD: 5, CHALLENGE: 1, UNKNOWN: 1 },
  },
  engagement: {
    questionsPerStudent: distribution(10, 12, 5.5, 10, 6, 15),
    sessionsPerStudent: distribution(10, 3, 1.2, 3, 2, 4),
    activeDaysPerStudent: distribution(10, 2, 1, 2, 1, 3),
  },
  courses: [
    {
      courseId: 'PRF192', courseName: 'Programming Fundamentals', studentCount: 40, activeStudentCount: 10, questionCount: 120,
      sessionCount: 30, escalationCount: 5, aiRequestCount: 100, aiAnsweredCount: 90, progressPairs: 6, improved: 3, declined: 1,
    },
    {
      courseId: 'MAE101', courseName: 'Toán', studentCount: 0, activeStudentCount: 0, questionCount: 0,
      sessionCount: 0, escalationCount: 0, aiRequestCount: 0, aiAnsweredCount: 0, progressPairs: 0, improved: 0, declined: 0,
    },
  ],
};

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><AdminLearningStatisticsPage /></QueryClientProvider>);
}

describe('AdminLearningStatisticsPage', () => {
  beforeEach(() => {
    learningStatisticsApi.insights.mockResolvedValue(insights);
    learningStatisticsApi.students.mockResolvedValue([
      { studentId: 'u1', studentCode: 'SE1', studentName: 'An', courseCount: 1, questionCount: 3, sessionCount: 1, escalationCount: 2 },
    ]);
  });

  afterEach(() => vi.clearAllMocks());

  it('answers the three questions with rates, intervals and descriptive statistics', async () => {
    renderPage();

    expect(await screen.findByRole('heading', { name: '1. Mức độ sử dụng gia sư AI' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '2. Chất lượng phản hồi của AI' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '3. Kết quả học tập' })).toBeInTheDocument();

    // 10 of 40 students used the AI tutor: 25% with its Wilson interval.
    expect(screen.getByText('25%')).toBeInTheDocument();
    expect(screen.getByText(/n = 10\/40 · KTC 95%: 14,2-40,2%/)).toBeInTheDocument();
    // 90 of 100 requests answered; 5 escalations per 120 questions.
    expect(screen.getByText('90%')).toBeInTheDocument();
    expect(screen.getByText('4,2 / 100 câu')).toBeInTheDocument();
    expect(screen.getByText('8 giây')).toBeInTheDocument();

    const statuses = screen.getByRole('list', { name: 'Số yêu cầu theo kết quả xử lý' });
    expect(within(statuses).getByText('Thành công')).toBeInTheDocument();
    expect(within(statuses).getByText('(80%)')).toBeInTheDocument();

    const matrix = screen.getByRole('table', { name: /Ma trận chuyển mức hỗ trợ/ });
    expect(within(matrix).getAllByRole('row')).toHaveLength(4);
    expect(screen.getByRole('table', { name: /Thống kê mô tả/ })).toBeInTheDocument();
    expect(screen.getByText('12 ± 5,5')).toBeInTheDocument();

    expect(screen.queryByText(/Tỉ lệ đúng/)).toBeNull();
    expect(screen.queryByText(/Đúng \/ sai/)).toBeNull();
  });

  it('lists courses with derived indicators and hides courses without students by default', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: 'Theo môn' }));

    expect(await screen.findByText('PRF192')).toBeInTheDocument();
    expect(screen.queryByText('MAE101')).toBeNull();
    expect(screen.getByText('10 (25%)')).toBeInTheDocument();
    expect(screen.getByText('90% (90/100)')).toBeInTheDocument();
    expect(screen.getByText('3/6 (50%)')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Tất cả môn'));
    expect(await screen.findByText('MAE101')).toBeInTheDocument();
    expect(learningStatisticsApi.insights).toHaveBeenCalledTimes(1);
  });

  it('shows students without correct or wrong answer columns', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: /Sinh viên/ }));
    expect(await screen.findByText('An')).toBeInTheDocument();
    expect(screen.getAllByText('Nhờ giảng viên').length).toBeGreaterThan(0);
    expect(screen.queryByText(/Tỉ lệ đúng/)).toBeNull();
  });
});
