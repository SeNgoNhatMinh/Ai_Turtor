import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import {
  fireEvent, render, screen, waitFor, within,
} from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import AdminLearningStatisticsPage from '../../src/features/learning-statistics/AdminLearningStatisticsPage';
import { outreachApi } from '../../src/services/adminManagementApi';
import { learningStatisticsApi } from '../../src/services/learningStatisticsApi';

vi.mock('../../src/services/learningStatisticsApi', () => ({
  learningStatisticsApi: {
    overview: vi.fn(), insights: vi.fn(), courses: vi.fn(), course: vi.fn(), students: vi.fn(), student: vi.fn(),
    teachers: vi.fn(), seniors: vi.fn(), quizzes: vi.fn(), attention: vi.fn(), courseClasses: vi.fn(), studentTimeline: vi.fn(),
    replyTimes: vi.fn(), unusedClasses: vi.fn(),
  },
}));

vi.mock('../../src/services/adminManagementApi', () => ({
  semestersApi: { list: vi.fn().mockResolvedValue([]) },
  outreachApi: { overview: vi.fn(), messageStudent: vi.fn(), remindTeacher: vi.fn() },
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

const quizzes = {
  range: { from: null, to: null },
  attemptCount: 5,
  unfinishedCount: 1,
  studentCount: 3,
  scopeStudentCount: 4,
  scores: distribution(5, 53, 10, 50, 40, 60),
  scoreBands: { LOW: 2, MEDIUM: 2, HIGH: 1 },
  weekly: [
    { date: '2026-11-30', attemptCount: 3, averagePercent: 50 },
    { date: '2026-12-14', attemptCount: 2, averagePercent: 57.5 },
  ],
  courses: [
    {
      courseId: 'PRF192', courseName: 'Programming Fundamentals', studentCount: 2, attemptCount: 3, unfinishedCount: 1, averagePercent: 51.3, lowCount: 2,
    },
  ],
};

const attention = {
  range: { from: null, to: null },
  inactiveDays: 14,
  lowQuizPercent: 50,
  minQuizCount: 2,
  counts: { HIGH_SUPPORT: 0, DECLINED: 1, LOW_QUIZ: 1, INACTIVE: 1, NEVER_USED: 1 },
  students: [
    {
      studentId: 'a',
      studentCode: 'SE10',
      studentName: 'Trần Bình',
      email: 'binh@fpt.edu.vn',
      classes: ['PRF192/SE01'],
      lastActivityAt: '2026-12-10T08:00:00',
      reasons: [
        { type: 'DECLINED', courseId: 'PRF192', fromLevel: 'STANDARD', toLevel: 'HIGH_SUPPORT' },
        { type: 'LOW_QUIZ', courseId: 'PRF192', quizAverage: 35, quizCount: 2 },
      ],
    },
    {
      studentId: 'c',
      studentCode: 'SE11',
      studentName: 'Lê Chi',
      email: 'chi@fpt.edu.vn',
      lastActivityAt: '2026-11-01T08:00:00',
      classes: ['PRF192/SE02'],
      reasons: [{ type: 'INACTIVE', inactiveDays: 44 }],
    },
    {
      studentId: 'e', studentCode: 'SE12', studentName: 'Phạm Em', email: 'em@fpt.edu.vn', classes: ['PRF192/SE01'],
      lastActivityAt: null, reasons: [{ type: 'NEVER_USED' }],
    },
  ],
};

const totals = (studentCount, askedStudentCount, questionCount, levels) => ({
  studentCount, askedStudentCount, questionCount, answeredStudentCount: 0, answeredCount: 0, correctCount: 0, wrongCount: 0,
  correctRate: null, sessionCount: 0, escalationCount: 1,
  studentsByLevel: {
    HIGH_SUPPORT: 0, STANDARD: 0, CHALLENGE: 0, UNKNOWN: 0, ...levels,
  },
  lastActivityAt: null,
});

const courseClasses = {
  courseId: 'PRF192',
  courseName: 'Programming Fundamentals',
  classes: [
    {
      classId: 'SE01', semesterId: 'FA26', status: 'ACTIVE', teacherId: 't1', teacherName: 'Thầy Một',
      totals: totals(10, 4, 18, { HIGH_SUPPORT: 1, STANDARD: 3 }), progressPairs: 4, improved: 1, declined: 2,
      quizStudentCount: 2, quizAttemptCount: 3, quizAverage: 55.5, quizLowCount: 1,
    },
    {
      classId: null, semesterId: null, status: null, teacherId: null, teacherName: null,
      totals: totals(1, 1, 2, {}), progressPairs: 0, improved: 0, declined: 0,
      quizStudentCount: 0, quizAttemptCount: 0, quizAverage: null, quizLowCount: 0,
    },
  ],
};

const timeline = {
  studentId: 'a',
  courses: [
    {
      courseId: 'PRF192', courseName: 'Programming Fundamentals', firstLevel: 'STANDARD', latestLevel: 'HIGH_SUPPORT', trend: 'DECLINED',
      sessionCount: 2, questionCount: 3, quizCount: 2, quizAverage: 35, escalationCount: 1, lastActivityAt: '2026-12-04T10:00:00',
      sessions: [{ at: '2026-12-01T09:00:00', supportLevel: 'STANDARD' }, { at: '2026-12-03T09:00:00', supportLevel: 'HIGH_SUPPORT' }],
      quizzes: [{ at: '2026-12-02T10:00:00', percent: 40 }, { at: '2026-12-04T10:00:00', percent: 30 }],
      questionDays: [{ date: '2026-12-02', count: 3 }],
      escalations: [{ at: '2026-12-03T11:00:00', status: 'COMPLETED', teacherName: 'Teacher A' }],
    },
    {
      courseId: 'DBI202', courseName: 'Database', firstLevel: 'CHALLENGE', latestLevel: 'CHALLENGE', trend: null,
      sessionCount: 1, questionCount: 0, quizCount: 0, quizAverage: null, escalationCount: 0, lastActivityAt: '2026-11-20T09:00:00',
      sessions: [{ at: '2026-11-20T09:00:00', supportLevel: 'CHALLENGE' }], quizzes: [], questionDays: [], escalations: [],
    },
  ],
};

function renderPage(address = '/admin/learning-statistics') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={[address]}>
      <QueryClientProvider client={client}><AdminLearningStatisticsPage /></QueryClientProvider>
    </MemoryRouter>,
  );
}

describe('AdminLearningStatisticsPage', () => {
  beforeEach(() => {
    learningStatisticsApi.insights.mockResolvedValue(insights);
    learningStatisticsApi.attention.mockResolvedValue(attention);
    learningStatisticsApi.quizzes.mockResolvedValue(quizzes);
    learningStatisticsApi.unusedClasses.mockResolvedValue([]);
    outreachApi.overview.mockResolvedValue({ days: 30, messages: [], reminders: [] });
    learningStatisticsApi.courseClasses.mockResolvedValue(courseClasses);
    learningStatisticsApi.studentTimeline.mockResolvedValue(timeline);
    learningStatisticsApi.course.mockImplementation((courseId, params) => Promise.resolve({
      course: { courseId, courseName: 'Programming Fundamentals', totals: totals(11, 5, 20, {}), ai: null },
      classId: params.classId || null,
      classIds: ['SE01'],
      students: [],
    }));
    learningStatisticsApi.student.mockResolvedValue({ student: { studentId: 'a', studentCode: 'SE10', studentName: 'Trần Bình' }, courses: [] });
    learningStatisticsApi.students.mockResolvedValue([
      { studentId: 'u1', studentCode: 'SE1', studentName: 'An', courseCount: 1, questionCount: 3, sessionCount: 1, escalationCount: 2 },
    ]);
  });

  afterEach(() => vi.clearAllMocks());

  it('answers the three questions with rates, plain counts and descriptive statistics', async () => {
    renderPage();

    expect(await screen.findByRole('heading', { name: '1. Mức độ sử dụng gia sư AI' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '2. Chất lượng phản hồi của AI' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '3. Kết quả học tập' })).toBeInTheDocument();

    // 10 of 40 students used the AI tutor. The interval is in the note, not on the card.
    expect(screen.getByText('25%')).toBeInTheDocument();
    expect(screen.getByText('10 / 40 sinh viên')).toBeInTheDocument();
    expect(screen.queryByText(/KTC|14,2-40,2%/)).toBeNull();
    fireEvent.mouseEnter(screen.getByLabelText('Cách tính: Tỉ lệ SV đã dùng gia sư AI'));
    expect(await screen.findByText(/Khoảng tin cậy 95%: 14,2-40,2%\./)).toBeInTheDocument();
    expect(screen.getByText('Mỗi SV thường hỏi khoảng 10 câu')).toBeInTheDocument();
    expect(screen.getByText('90 / 100 yêu cầu')).toBeInTheDocument();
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

  it('shows how one student did in each course over time', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: 'Cần chú ý (2)' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Xem Trần Bình theo từng môn' }));

    const section = await screen.findByRole('region', { name: 'Diễn biến theo môn' });
    await waitFor(() => expect(section).toHaveTextContent('Mức: Tiêu chuẩn đến Hỗ trợ cao (Cần hỗ trợ nhiều hơn)'));
    expect(section).toHaveTextContent('Quiz: 2 bài, TB 35%');
    expect(within(section).getByRole('img', { name: 'Biểu đồ mức hỗ trợ của từng lượt học' })).toBeInTheDocument();
    expect(within(section).getByRole('img', { name: 'Biểu đồ điểm từng bài quiz' })).toBeInTheDocument();
    // Newest first: the 30% quiz, then the question to the teacher.
    const rows = within(section).getAllByRole('row').slice(1);
    expect(rows[0]).toHaveTextContent('Quiz luyện tập30%');
    expect(rows[1]).toHaveTextContent('Nhờ giảng viên');
    expect(rows[1]).toHaveTextContent('Giảng viên: Teacher A');
    expect(within(section).getByText('3 câu trong ngày')).toBeInTheDocument();

    fireEvent.mouseDown(within(section).getByRole('combobox', { name: 'Chọn môn để xem diễn biến' }));
    fireEvent.click(await screen.findByTitle('DBI202 - Database (1 lượt học)'));
    await waitFor(() => expect(section).toHaveTextContent('Mức: Thử thách (chưa đủ 2 lượt học có mức)'));
    expect(within(section).getByText('Chưa nộp bài quiz luyện tập nào.')).toBeInTheDocument();
    expect(learningStatisticsApi.studentTimeline).toHaveBeenCalledWith('a', expect.anything(), expect.anything());
  });

  it('compares each overview number with the period just before the chosen dates', async () => {
    const previous = {
      ...insights,
      population: { ...insights.population, activeStudentCount: 8, questionCount: 150 },
      progress: { ...insights.progress, pairCount: 4, improved: 1, same: 2, declined: 1 },
    };
    learningStatisticsApi.insights.mockImplementation((range) => Promise.resolve(range.from === '2026-11-01' ? previous : insights));
    renderPage();
    expect(await screen.findByText('Chọn ngày bắt đầu hoặc học kỳ để so với kỳ trước')).toBeInTheDocument();
    expect(screen.queryByText(/điểm % · tốt hơn/)).toBeNull();

    fireEvent.change(screen.getByLabelText('Từ ngày'), { target: { value: '2026-12-01' } });
    fireEvent.change(screen.getByLabelText('Đến ngày'), { target: { value: '2026-12-30' } });

    // 30 days: the previous period is 01/11 - 30/11.
    expect(await screen.findByText('+5 điểm % · có tăng, vẫn còn thấp so với kỳ trước')).toBeInTheDocument();
    expect(screen.getByText('-30 (-20%) · kém hơn so với kỳ trước')).toBeInTheDocument();
    expect(screen.getByText('+25 điểm % · tốt hơn so với kỳ trước')).toBeInTheDocument();
    expect(screen.getAllByText('Không đổi so với kỳ trước').length).toBeGreaterThan(0);
    expect(learningStatisticsApi.insights).toHaveBeenCalledWith({ from: '2026-11-01', to: '2026-11-30' }, expect.anything());
  });

  it('puts the classes of a course side by side and opens the students of one class', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: 'Theo môn' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Xem sinh viên môn PRF192' }));

    const compare = await screen.findByRole('region', { name: 'So sánh các lớp' });
    const se01 = (await within(compare).findByText('SE01')).closest('tr');
    expect(se01).toHaveTextContent('Kỳ FA26');
    expect(se01).toHaveTextContent('Thầy Một');
    expect(se01).toHaveTextContent('4/10 (40%)');
    expect(se01).toHaveTextContent('18 (4,5)');
    expect(se01).toHaveTextContent('1/4 (25%)');
    expect(se01).toHaveTextContent('2/4 (50%)');
    expect(se01).toHaveTextContent('55,5% (3)');
    expect(within(compare).getByText('Chưa xếp lớp').closest('tr')).toHaveTextContent('1/1 (100%)');

    fireEvent.click(within(compare).getByRole('button', { name: 'Xem sinh viên lớp SE01' }));
    await waitFor(() => expect(learningStatisticsApi.course).toHaveBeenLastCalledWith('PRF192', expect.objectContaining({ classId: 'SE01' }), expect.anything()));
    // With one class chosen the comparison steps aside.
    await waitFor(() => expect(screen.queryByRole('region', { name: 'So sánh các lớp' })).toBeNull());
    expect(learningStatisticsApi.courseClasses).toHaveBeenCalledTimes(1);
  });

  it('shows students without correct or wrong answer columns', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: /Sinh viên/ }));
    expect(await screen.findByText('An')).toBeInTheDocument();
    expect(screen.getAllByText('Nhờ giảng viên').length).toBeGreaterThan(0);
    expect(screen.queryByText(/Tỉ lệ đúng/)).toBeNull();
  });

  it('keeps students who never used the tutor apart and filters by class', async () => {
    renderPage('/admin/learning-statistics?tab=attention&reason=NEVER_USED');
    const em = (await screen.findByText('Phạm Em')).closest('tr');
    expect(em).toHaveTextContent('PRF192/SE01');
    expect(em).toHaveTextContent('Chưa dùng AI');
    expect(em).toHaveTextContent('Chưa có');
    expect(screen.queryByText('Trần Bình')).toBeNull();
    // Only the tab of the address is loaded.
    expect(learningStatisticsApi.insights).not.toHaveBeenCalled();

    fireEvent.click(screen.getByText('Đã học (2)'));
    expect(screen.queryByText('Phạm Em')).toBeNull();
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo lớp' }));
    fireEvent.click(await screen.findByTitle('PRF192/SE02'));
    expect(screen.getByText('Lê Chi')).toBeInTheDocument();
    expect(screen.queryByText('Trần Bình')).toBeNull();
  });

  it('prints the overview and lists classes nobody uses under the courses', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    learningStatisticsApi.unusedClasses.mockResolvedValue([
      { courseId: 'DBI202', courseName: 'Database', classId: 'SE05', semesterId: 'FA26', teacherName: null, studentCount: 30 },
    ]);
    renderPage();
    await screen.findByRole('heading', { name: '1. Mức độ sử dụng gia sư AI' });
    fireEvent.click(screen.getByRole('button', { name: 'In báo cáo' }));
    expect(print).toHaveBeenCalledTimes(1);

    fireEvent.click(screen.getByRole('tab', { name: 'Theo môn' }));
    const section = await screen.findByRole('region', { name: 'Lớp chưa có sinh viên nào hỏi gia sư AI (1)' });
    expect(section).toHaveTextContent('DBI202/SE05');
    expect(section).toHaveTextContent('Chưa có giảng viên');
    expect(screen.queryByRole('button', { name: 'In báo cáo' })).toBeNull();
    print.mockRestore();
  });

  it('lists students needing attention with every reason, filters them and opens one', async () => {
    renderPage();
    // The attention list loads with the overview, so the tab already shows the count.
    fireEvent.click(await screen.findByRole('tab', { name: 'Cần chú ý (2)' }));

    const binh = (await screen.findByText('Trần Bình')).closest('tr');
    expect(binh).toHaveTextContent('Học kém đi · PRF192: Tiêu chuẩn → Hỗ trợ cao');
    expect(binh).toHaveTextContent('Điểm quiz thấp · PRF192: quiz TB 35% (2 bài)');
    expect(screen.getByText('Lê Chi').closest('tr')).toHaveTextContent('Lâu không học · 44 ngày');

    fireEvent.click(screen.getByText('Điểm quiz thấp (1)'));
    expect(screen.queryByText('Lê Chi')).toBeNull();
    expect(screen.getByText(/dưới 50%, tính trên từ 2 bài/)).toBeInTheDocument();

    fireEvent.click(screen.getByText('Đã học (2)'));
    fireEvent.change(screen.getByRole('searchbox', { name: 'Tìm sinh viên cần chú ý' }), { target: { value: 'chi' } });
    expect(screen.queryByText('Trần Bình')).toBeNull();
    expect(screen.getByText('Lê Chi')).toBeInTheDocument();

    fireEvent.change(screen.getByRole('searchbox', { name: 'Tìm sinh viên cần chú ý' }), { target: { value: 'binh' } });
    fireEvent.click(screen.getByRole('button', { name: 'Xem Trần Bình theo từng môn' }));
    expect(await screen.findByText('SE10 Trần Bình')).toBeInTheDocument();
    expect(learningStatisticsApi.student).toHaveBeenCalledWith('a', expect.anything(), expect.anything());
    expect(learningStatisticsApi.attention).toHaveBeenCalledTimes(1);
  });

  it('shows quiz practice with rates, score bands and courses', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: 'Quiz luyện tập' }));

    expect(await screen.findByRole('heading', { name: '1. Quiz luyện tập' })).toBeInTheDocument();
    expect(screen.getByText('1 bài tạo rồi bỏ dở')).toBeInTheDocument();
    // 3 of 4 students practised; 2 of 5 quizzes under 50%.
    expect(screen.getByText('75%')).toBeInTheDocument();
    expect(screen.getAllByText('40%').length).toBeGreaterThan(0);
    expect(screen.getByText('53%')).toBeInTheDocument();
    const bands = screen.getByRole('list', { name: 'Số bài quiz theo mức điểm' });
    expect(within(bands).getByText('Dưới 50%')).toBeInTheDocument();

    const course = screen.getByText('PRF192').closest('tr');
    expect(course).toHaveTextContent('51,3%');
    expect(course).toHaveTextContent('2 (66,7%)');
    expect(learningStatisticsApi.quizzes).toHaveBeenCalledTimes(1);
  });

  it('shows how long students wait for a teacher and the questions still waiting', async () => {
    learningStatisticsApi.teachers.mockResolvedValue([
      { teacherId: 't1', name: 'Thầy Một', email: 't1@x.vn', classCount: 1, classes: ['PRF192/SE01'], totals: totals(10, 4, 20, {}),
        escalationAssigned: 5, escalationResolved: 3, escalationOpen: 1 },
    ]);
    learningStatisticsApi.replyTimes.mockResolvedValue({
      range: { from: null, to: null },
      summary: { assigned: 7, replied: 4, waiting: 2, closedWithoutReply: 1, replyMinutes: { ...distribution(4, 11.5, 12, 7, 3.5, 15), max: 30, p90: 24 },
        overdue: 1, notPicked: 142, oldestNotPickedMinutes: 2880 },
      teachers: [
        { teacherId: 't2', name: 'Cô Hai', assigned: 2, replied: 1, waiting: 1, closedWithoutReply: 0,
          replyMinutes: { ...distribution(1, 2, null, 2, 2, 2), max: 2 }, oldestWaitingMinutes: 60 },
        { teacherId: 't1', name: 'Thầy Một', assigned: 5, replied: 3, waiting: 1, closedWithoutReply: 1,
          replyMinutes: { ...distribution(3, 14.7, 13.6, 10, 7, 20), max: 30 }, oldestWaitingMinutes: 1440 },
      ],
      waiting: [
        { escalationId: 'e3', studentName: 'Trần Bình', courseId: 'PRF192', courseName: 'Programming Fundamentals',
          teacherId: 't1', teacherName: 'Thầy Một', assignedAt: '2026-12-19T12:00:00', waitedMinutes: 1440 },
        { escalationId: 'e6', studentName: 'Lê Chi', courseId: 'PRF192', courseName: null,
          teacherId: 't2', teacherName: 'Cô Hai', assignedAt: '2026-12-20T11:00:00', waitedMinutes: 60 },
      ],
    });
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: 'Giảng viên' }));

    expect(await screen.findByRole('heading', { name: '1. Thời gian chờ giảng viên trả lời' })).toBeInTheDocument();
    expect(screen.getByText('7 phút')).toBeInTheDocument();
    expect(screen.getByText('Một nửa số câu chờ từ 3,5 phút đến 15 phút (4 câu)')).toBeInTheDocument();
    expect(screen.getByText('90% số câu được trả lời trong 24 phút')).toBeInTheDocument();
    expect(screen.getByText('1 câu đóng khi chưa có trả lời')).toBeInTheDocument();
    expect(screen.getByText('Đã giao, chưa trả lời')).toBeInTheDocument();
    // The overview (still mounted) uses the same words for the same requests.
    expect(screen.getAllByText('Chưa chọn giảng viên').length).toBeGreaterThan(0);
    expect(screen.getByText('142')).toBeInTheDocument();
    expect(screen.getByText('Câu cũ nhất: 2 ngày trước')).toBeInTheDocument();

    const replyTable = screen.getByRole('heading', { name: '1. Thời gian chờ giảng viên trả lời' }).closest('section');
    const mot = within(replyTable).getByText('Thầy Một').closest('tr');
    expect(mot).toHaveTextContent('10 phút (7 phút - 20 phút)');
    expect(mot).toHaveTextContent('1 (lâu nhất 1 ngày)');

    const waiting = screen.getByRole('heading', { name: '2. Câu hỏi đã giao, chưa trả lời' }).closest('section');
    const rows = within(waiting).getAllByRole('row').slice(1);
    expect(rows[0]).toHaveTextContent('Trần Bình');
    expect(rows[0]).toHaveTextContent('1 ngày');
    expect(rows[1]).toHaveTextContent('1 giờ');

    // The search box of the tab also filters the waiting list.
    fireEvent.change(screen.getByPlaceholderText('Tìm tên, email, lớp'), { target: { value: 'hai' } });
    expect(within(waiting).queryByText('Trần Bình')).toBeNull();
    expect(within(waiting).getByText('Lê Chi')).toBeInTheDocument();
    expect(learningStatisticsApi.replyTimes).toHaveBeenCalledTimes(1);
  });

  it('sends a student a message the admin can change first', async () => {
    outreachApi.messageStudent.mockRejectedValueOnce(new Error('mất mạng')).mockResolvedValue({ targetId: 'a' });
    renderPage('/admin/learning-statistics?tab=attention');
    fireEvent.click(await screen.findByRole('button', { name: 'Nhắn Trần Bình' }));

    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent('Nhắn sinh viên Trần Bình');
    const box = within(dialog).getByLabelText('Nội dung tin nhắn');
    expect(box.value).toContain('Chào Trần Bình,');
    expect(box.value).toContain('PRF192');
    fireEvent.change(box, { target: { value: '   ' } });
    expect(within(dialog).getByRole('button', { name: 'Gửi' })).toBeDisabled();
    fireEvent.change(box, { target: { value: ' Mai gặp giảng viên nhé ' } });

    // A failed send keeps the dialog and the text.
    fireEvent.click(within(dialog).getByRole('button', { name: 'Gửi' }));
    expect(await within(dialog).findByRole('alert')).toBeInTheDocument();
    expect(box.value).toBe(' Mai gặp giảng viên nhé ');

    outreachApi.overview.mockResolvedValue({
      days: 30, reminders: [], messages: [{ targetId: 'a', text: 'Mai gặp giảng viên nhé', sentAt: '2026-12-27T10:00:00', readAt: null }],
    });
    fireEvent.click(await within(dialog).findByRole('button', { name: /Gửi$/ }));
    await waitFor(() => expect(outreachApi.messageStudent).toHaveBeenLastCalledWith('a', 'Mai gặp giảng viên nhé'));
    expect(await screen.findByText(/^Đã nhắn .*chưa xem$/)).toBeInTheDocument();
  });

  it('reminds the teacher of a waiting question once a day', async () => {
    learningStatisticsApi.teachers.mockResolvedValue([]);
    const waiting = (escalationId, studentName) => ({
      escalationId, studentName, courseId: 'PRF192', teacherId: 't1', teacherName: 'Thầy Một', assignedAt: '2026-12-19T12:00:00', waitedMinutes: 1440,
    });
    learningStatisticsApi.replyTimes.mockResolvedValue({ summary: {}, teachers: [], waiting: [
      waiting('e3', 'Trần Bình'), waiting('e6', 'Lê Chi'), { ...waiting('e7', 'Phạm Em'), removedByTeacher: true }] });
    outreachApi.overview.mockResolvedValue({
      days: 30, messages: [], reminders: [{ targetId: 'e6', sentAt: new Date().toISOString(), readAt: new Date().toISOString() }],
    });
    outreachApi.remindTeacher.mockResolvedValue({ targetId: 'e3' });
    renderPage('/admin/learning-statistics?tab=teachers');

    expect(await screen.findByText(/^Đã nhắc .*đã xem$/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Nhắc Thầy Một trả lời Lê Chi' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Nhắc Thầy Một trả lời Phạm Em' })).toBeNull();
    expect(screen.getByText(/đã bỏ khỏi hộp hỗ trợ/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Nhắc Thầy Một trả lời Trần Bình' }));
    expect(outreachApi.remindTeacher).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole('button', { name: 'Nhắc' }));
    await waitFor(() => expect(outreachApi.remindTeacher).toHaveBeenCalledWith('e3'));
  });
});
