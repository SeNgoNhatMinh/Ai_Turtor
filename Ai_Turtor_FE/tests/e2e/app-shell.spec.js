import { expect, test } from '@playwright/test';

const unexpectedApiRequests = new WeakMap();

async function mockBackend(page, unexpectedRequests) {
  await page.route('**/api/**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());

    if (url.pathname === '/api/users/login') {
      const email = request.postDataJSON()?.email;
      const account = {
        'admin@example.com': {
          id: 'admin-1',
          fullName: 'E2E Admin',
          role: 'ADMIN',
        },
        'senior@example.com': {
          id: 'senior-1',
          fullName: 'E2E Senior',
          role: 'SENIOR_MENTOR',
        },
        'teacher@example.com': {
          id: 'teacher-1',
          fullName: 'E2E Teacher',
          role: 'TEACHER',
        },
      }[email] || {
        id: 'student-1',
        fullName: 'E2E Student',
        role: 'STUDENT',
      };
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          token: 'e2e-token',
          id: account.id,
          userId: account.id,
          fullName: account.fullName,
          email,
          role: account.role,
        }),
      });
      return;
    }

    if (url.pathname.includes('/students/student-1/enrollments')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          enrollments: [{
            id: 'enrollment-1',
            studentId: 'student-1',
            courseId: 'PRO192',
            courseName: 'Object-Oriented Programming',
            classId: 'SE1833',
            className: 'Class SE1833',
            status: 'ACTIVE',
          }],
        }),
      });
      return;
    }

    if (url.pathname === '/api/courses' && request.method() === 'GET') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          courses: [{ courseId: 'PRO192', courseName: 'Object-Oriented Programming' }],
        }),
      });
      return;
    }

    if (url.pathname === '/api/mentors/teacher-1/courses' && request.method() === 'GET') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          courses: [{ courseId: 'PRO192', courseName: 'Object-Oriented Programming' }],
        }),
      });
      return;
    }

    const explicitGetContracts = {
      '/api/students/student-1/dashboard': {
        studentId: 'student-1',
        courseId: 'PRO192',
        suggestions: [
          'Vì tài liệu không cung cấp thông tin về hướng đi của môn PRJ, hãy ôn lại các chủ đề còn yếu trước khi tạo quiz tự ôn.',
        ],
      },
      '/api/notifications': { notifications: [] },
      '/api/ai/student-llm': { configured: false },
      '/api/ai/conversations': { conversations: [] },
      '/api/courses/PRO192/materials': { materials: [] },
      '/api/courses/PRO192/learning-guide': { courseId: 'PRO192', topics: [], status: 'NO_SYLLABUS' },
      '/api/students/student-1/courses/PRO192/classes/SE1833/materials': { materials: [] },
      '/api/tutor/students/student-1/courses/PRO192/support-profile': {},
      '/api/tutor/students/student-1/courses/PRO192/question-quota': { used: 0, remaining: 10, limit: 10 },
      '/api/tts/voices': [],
      '/api/tutor/students/student-1/courses/PRO192/memory': {},
      '/api/tutor/students/student-1/courses/PRO192/quizzes': { quizzes: [] },
      '/api/tutor/escalations/history': { escalations: [] },
      '/api/students/student-1/improve-plans': { content: [] },
      '/api/students/student-1/courses/PRO192/improve-plan': {},
      '/api/admin/dashboard/stats': {},
      '/api/health/llm-diagnostics': {
        diagnostics: {
          apiKeyValid: true,
          openRouterConnectivity: true,
          ollamaConnectivity: true,
          providerCount: 3,
          activeProviderCount: 2,
          providers: [
            {
              providerId: 'groq-1',
              label: 'Groq 1',
              effectiveModel: 'openai/gpt-oss-120b',
              effectiveEnabled: true,
              apiKeyConfigured: true,
            },
            {
              providerId: 'openrouter-primary',
              label: 'OpenRouter primary',
              effectiveModel: 'nvidia/nemotron-3-super-120b-a12b:free',
              effectiveEnabled: true,
              apiKeyConfigured: true,
            },
            {
              providerId: 'openrouter-fallback',
              label: 'OpenRouter fallback',
              effectiveModel: 'nvidia/nemotron-3-ultra-550b-a55b:free',
              effectiveEnabled: false,
              apiKeyConfigured: true,
            },
          ],
          configDetails: { activeModel: 'nvidia/nemotron-3-super-120b-a12b:free' },
        },
      },
      '/api/harness/logs': { logs: [] },
      '/api/admin/users': { users: [] },
      '/api/admin/mentors': { mentors: [] },
      '/api/admin/mentor-escalations': { escalations: [] },
      '/api/tutor/answer-reviews': { reviews: [] },
      '/api/tutor/answer-reviews/senior-pending': { reviews: [] },
      '/api/tutor/escalations/knowledge-candidates': { candidates: [] },
      '/api/mentors/teacher-1/dashboard': {},
      '/api/teachers/teacher-1/classes': { classes: [] },
      '/api/academic/courses/PRO192/class-sections': {
        classSections: [{
          classId: 'SE1840',
          courseId: 'PRO192',
          teacherId: 'teacher-1',
          teacherName: 'E2E Teacher',
          teacherEmail: 'teacher@example.com',
          status: 'ACTIVE',
        }],
      },
      '/api/mentors': { mentors: [] },
      '/api/v2/expert-training/chapters/suggested': {
        chapters: [{
          id: 'chapter-oop',
          chapterKey: 'object-oriented-programming',
          courseId: 'PRO192',
          title: 'Object-Oriented Programming',
          status: 'CONFIRMED',
          detectedFrom: 'PDF_BOOKMARK',
          materialHealth: 'MATERIAL_OK',
          chunkCount: 8,
          tocLevel: 1,
        }],
      },
      '/api/v2/expert-training/coverage-gaps': { gaps: [] },
      '/api/v2/expert-training/tasks': { tasks: [] },
      '/api/v2/expert-training/gold-qa': { content: [] },
      '/api/v2/expert-training/rubrics': { content: [] },
      '/api/v2/expert-training/eval-runs': { runs: [] },
      '/api/tutor/answer-cache/stats': {
        courseId: 'PRO192',
        total: 1,
        byReviewStatus: { ACTIVE: 1, SENIOR_APPROVED: 0, SENIOR_CORRECTED: 0, DISABLED: 0 },
      },
      '/api/tutor/answer-cache': {
        count: 1,
        entries: [{
          id: 'cache-1',
          courseId: 'PRO192',
          classId: 'SE1833',
          mode: 'RAG',
          question: 'Servlet là gì?',
          answer: 'Servlet là thành phần xử lý request HTTP trên server.',
          reviewStatus: 'ACTIVE',
          confidence: 0.88,
          semanticReady: true,
          groundingType: 'COURSE_MATERIAL',
          sources: ['material-java-core'],
          createdAt: '2026-08-17T10:00:00Z',
        }],
      },
      '/api/admin/llm-providers': { providers: [] },
      '/api/admin/llm-providers/stats': { providers: [] },
      '/api/admin/ai-logs': { logs: [], summary: {} },
      '/api/admin/ai-worker-traces/requests': { items: [], statusCounts: {}, totalElements: 0 },
      '/api/tutor/answer-cache/diagnostics': {},
      '/api/tutor/answer-cache/hits/recent': { hits: [] },
      '/api/admin/materials/reindex-runs/current': {},
    };
    if (request.method() === 'GET' && Object.hasOwn(explicitGetContracts, url.pathname)) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(explicitGetContracts[url.pathname]),
      });
      return;
    }

    unexpectedRequests.push(`${request.method()} ${url.pathname}${url.search}`);
    await route.fulfill({
      status: 501,
      contentType: 'application/json',
      body: JSON.stringify({ message: `Unhandled E2E API route: ${request.method()} ${url.pathname}` }),
    });
  });
}

async function signIn(page) {
  await page.goto('/login');
  await page.getByLabel('Email').fill('student@example.com');
  await page.getByLabel('Mật khẩu').fill('secret1');
  await page.locator('.login-submit').click();
  await expect(page).toHaveURL(/\/student\/dashboard$/);
  await page.goto('/student/chat');
  await expect(page).toHaveURL(/\/student\/chat$/);
}

async function signInAsAdmin(page) {
  await page.goto('/login');
  await page.getByLabel('Email').fill('admin@example.com');
  await page.getByLabel('Mật khẩu').fill('secret1');
  await page.locator('.login-submit').click();
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
}

async function signInAsTeacher(page) {
  await page.goto('/login');
  await page.getByLabel('Email').fill('teacher@example.com');
  await page.getByLabel('Mật khẩu').fill('secret1');
  await page.locator('.login-submit').click();
  await expect(page).toHaveURL(/\/teacher\/classes$/);
}

async function signInAsSenior(page) {
  await page.goto('/login');
  await page.getByLabel('Email').fill('senior@example.com');
  await page.getByLabel('Mật khẩu').fill('secret1');
  await page.locator('.login-submit').click();
  await expect(page).toHaveURL(/\/senior\/review$/);
}

test.beforeEach(async ({ page }) => {
  const unexpectedRequests = [];
  unexpectedApiRequests.set(page, unexpectedRequests);
  await mockBackend(page, unexpectedRequests);
});

test.afterEach(async ({ page }) => {
  expect([...new Set(unexpectedApiRequests.get(page) || [])], 'Every E2E API request must have an explicit mock contract').toEqual([]);
});

test('student login resolves enrollment context and supports dark mode', async ({ page }) => {
  await signIn(page);
  await expect(page.getByText('Đang tải trang sinh viên...')).toHaveCount(0, { timeout: 15000 });
  await expect(page.getByText('Trò chuyện với AI Tutor', { exact: true }).first()).toBeVisible({ timeout: 15000 });
  await expect(page.getByLabel('Lớp đã ghi danh')).toContainText('SE1833');

  await page.getByRole('switch', { name: 'Dùng giao diện tối' }).click();
  await expect(page.locator('.app-container')).toHaveClass(/dark/);
  await expect(page.getByRole('switch', { name: 'Dùng giao diện sáng' })).toBeVisible();

  await page.goto('/student/progress');
  await expect(page).toHaveURL(/\/student\/dashboard$/);
});

test('main student workspace does not overflow the viewport', async ({ page }) => {
  await signIn(page);
  if (page.viewportSize().width <= 767) {
    await expect(page.locator('.app-guide')).toHaveCount(0);
    await page.getByRole('button', { name: 'Mở menu điều hướng' }).click();
    const mobileDrawer = page.getByRole('dialog', { name: 'FPT University AI Tutor' });
    await expect(mobileDrawer).toBeVisible();
    await expect(mobileDrawer.getByText('Trò chuyện AI Tutor', { exact: true })).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(mobileDrawer).not.toBeVisible();
  } else {
    await expect(page.locator('.app-guide')).not.toHaveClass(/app-guide--mini/);
    await expect(page.getByText('Trò chuyện AI Tutor', { exact: true })).toBeVisible();
  }
  await expect.poll(async () => page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    width: window.innerWidth,
  }))).toMatchObject({ width: page.viewportSize().width });

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(1);

  const historyPane = page.locator('.student-chat-history-pane');
  if (page.viewportSize().width > 760) {
    await page.getByRole('button', { name: 'Ẩn lịch sử trò chuyện' }).first().click();
    await expect.poll(() => historyPane.evaluate((node) => node.getBoundingClientRect().width)).toBeLessThanOrEqual(1);
    await page.getByRole('button', { name: 'Hiện lịch sử trò chuyện' }).click();
    await expect.poll(() => historyPane.evaluate((node) => node.getBoundingClientRect().width)).toBeGreaterThan(250);
  } else {
    await page.getByRole('button', { name: 'Hiện lịch sử trò chuyện' }).click();
    await expect(historyPane).toHaveClass(/is-open/);
    await page.getByRole('button', { name: 'Đóng lịch sử chat' }).click();
    await expect(historyPane).not.toHaveClass(/is-open/);
  }
});

test('long AI markdown does not add horizontal scrolling to the chat viewport', async ({ page }) => {
  await page.route('**/api/ai/conversations?*', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        conversations: [{
          conversationId: 'conversation-wide',
          title: 'Wide markdown answer',
          courseId: 'PRO192',
          classId: 'SE1833',
          messageCount: 2,
          userQuestionCount: 1,
          lastMessageAt: '2026-07-20T08:00:00Z',
        }],
      }),
    });
  });
  await page.route('**/api/ai/conversations/conversation-wide/messages?*', async (route) => {
    const wideTable = `| ${Array.from({ length: 8 }, (_, index) => `Column ${index + 1}`).join(' | ')} |\n| ${Array.from({ length: 8 }, () => '---').join(' | ')} |\n| ${Array.from({ length: 8 }, () => 'A very long table value').join(' | ')} |`;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        messages: [
          { id: 'user-wide', role: 'USER', content: `Explain ${'long-topic-'.repeat(35)}` },
          {
            id: 'assistant-wide',
            role: 'ASSISTANT',
            content: `# Long content\n\nhttps://example.com/${'unbroken-path-'.repeat(40)}\n\n${wideTable}\n\n\`\`\`javascript\nconst value = "${'long-code-value-'.repeat(45)}";\n\`\`\``,
            mode: 'RAG',
          },
        ],
      }),
    });
  });
  await page.route('**/api/ai/conversations/conversation-wide/pinned-messages?*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ messages: [] }),
    });
  });

  await signIn(page);
  const conversationTitle = page.getByText('Wide markdown answer', { exact: true });
  if (page.viewportSize().width <= 760) {
    await page.getByRole('button', { name: 'Hiện lịch sử trò chuyện' }).click();
  }
  await expect(conversationTitle).toBeVisible();
  await conversationTitle.click();
  await expect(page.getByText('Long content', { exact: true })).toBeVisible();

  const dimensions = await page.locator('.chat-workspace-messages-container').evaluate((node) => {
    const containerRect = node.getBoundingClientRect();
    const overflowing = [...node.querySelectorAll('*')]
      .map((element) => {
        const rect = element.getBoundingClientRect();
        return {
          tag: element.tagName,
          className: typeof element.className === 'string' ? element.className : '',
          clientWidth: element.clientWidth,
          scrollWidth: element.scrollWidth,
          left: Math.round(rect.left),
          right: Math.round(rect.right),
        };
      })
      .filter((item) => item.right > containerRect.right + 1 || item.left < containerRect.left - 1)
      .slice(0, 12);
    return {
      clientWidth: node.clientWidth,
      scrollWidth: node.scrollWidth,
      overflowing,
    };
  });
  expect(dimensions.scrollWidth, JSON.stringify(dimensions.overflowing, null, 2))
    .toBeLessThanOrEqual(dimensions.clientWidth + 1);

  const pageOverflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(pageOverflow).toBeLessThanOrEqual(1);
});

test('empty chat keeps the robot inside the visible message viewport', async ({ page }) => {
  await signIn(page);

  const messagePanel = page.locator('.chat-workspace-messages-container');
  const mascot = page.locator('.chat-empty-mascot');
  await expect(messagePanel).toBeVisible();
  await expect(mascot).toBeVisible();
  await expect.poll(() => messagePanel.evaluate((node) => node.scrollTop)).toBe(0);

  const panelBounds = await messagePanel.boundingBox();
  const mascotBounds = await mascot.boundingBox();
  expect(panelBounds).not.toBeNull();
  expect(mascotBounds).not.toBeNull();
  expect(mascotBounds.y).toBeGreaterThanOrEqual(panelBounds.y);
  expect(mascotBounds.y + mascotBounds.height).toBeLessThanOrEqual(panelBounds.y + panelBounds.height + 1);
});

test('study suggestions reset for a new chat and advance after a successful AI answer', async ({ page }) => {
  const welcomeTitle = 'Chào mừng đến với lộ trình PRJ301';
  const firstLesson = 'Tôi muốn tìm hiểu về Servlet và JSP.';
  const secondLesson = 'Học tiếp Session và request scope.';

  await page.route('**/api/courses/PRO192/learning-guide', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        welcomeMarkdown: `# ${welcomeTitle}\n\n## Gợi ý học tập\n- ${firstLesson}\n- Hướng dẫn tôi thực hành kiến trúc MVC.`,
      }),
    });
  });
  await page.route('**/api/ai/conversations?*', async (route) => {
    if (route.request().method() !== 'POST') {
      await route.fallback();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        conversationId: 'conversation-new-study',
        title: 'Cuộc trò chuyện mới',
        courseId: 'PRO192',
        classId: 'SE1833',
        messageCount: 0,
        userQuestionCount: 0,
      }),
    });
  });
  await page.route('**/api/ai/conversations/conversation-new-study/messages?*', async (route) => {
    await route.fulfill({ json: { messages: [] } });
  });
  await page.route('**/api/ai/conversations/conversation-new-study/pinned-messages?*', async (route) => {
    await route.fulfill({ json: { messages: [] } });
  });
  await page.route('**/webhook/student-chat', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        answer: 'Servlet tiếp nhận HTTP request và tạo HTTP response.',
        mode: 'RAG',
        outcome: 'ANSWERED',
        confidence: 0.95,
        used: 1,
        remaining: 9,
        limit: 10,
        nextImproveSuggestions: [{
          title: secondLesson,
          suggestionText: secondLesson,
        }],
      }),
    });
  });

  await signIn(page);

  await expect(page.getByRole('heading', { name: welcomeTitle })).toBeVisible();
  const welcomeSuggestions = page.getByRole('region', { name: 'Gợi ý học tập' });
  await expect(welcomeSuggestions.getByText(firstLesson, { exact: true })).toBeVisible();
  await welcomeSuggestions.getByRole('button', { name: /Học ngay/ }).first().click();

  await expect(page.getByRole('heading', { name: welcomeTitle })).toHaveCount(0);
  await expect(page.getByText('Servlet tiếp nhận HTTP request và tạo HTTP response.', { exact: true }))
    .toBeVisible();

  const nextSuggestions = page.getByRole('region', { name: 'Gợi ý học tập' });
  await expect(nextSuggestions.getByLabel(`${firstLesson} - Đã học`)).toBeVisible();
  await expect(nextSuggestions.getByText(secondLesson, { exact: true })).toBeVisible();
  await expect(nextSuggestions.getByRole('button', { name: /Học ngay/ })).toHaveCount(2);

  await page.getByRole('button', { name: 'Tạo cuộc trò chuyện mới' }).click();
  await expect(page.getByRole('heading', { name: welcomeTitle })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Gợi ý học tập' })
    .getByText(firstLesson, { exact: true })).toBeVisible();
});

test('student chat recovers a persisted backend answer when n8n returns memory only', async ({ page }) => {
  const question = 'Servlet container hoạt động như thế nào?';
  const answer = 'Servlet container quản lý vòng đời servlet và xử lý HTTP request.';
  let exchangePersisted = false;

  await page.route('**/api/ai/conversations?*', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        conversations: exchangePersisted ? [{
          conversationId: 'conversation-canonical-answer',
          title: 'Servlet container',
          courseId: 'PRO192',
          classId: 'SE1833',
          messageCount: 2,
          userQuestionCount: 1,
          lastMessageAt: '2026-08-10T15:30:00Z',
        }] : [],
      }),
    });
  });
  await page.route('**/webhook/student-chat', async (route) => {
    exchangePersisted = true;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        studentId: 'student-1',
        summary: 'Student memory returned by the incorrect Respond RAG node.',
        weakTopics: ['Servlet'],
      }),
    });
  });
  await page.route('**/api/ai/conversations/conversation-canonical-answer/messages?*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        messages: [
          { id: 'user-canonical-answer', role: 'USER', content: question },
          {
            id: 'assistant-canonical-answer',
            role: 'ASSISTANT',
            content: answer,
            mode: 'RAG',
            groundingType: 'COURSE_MATERIAL',
            sources: ['materialId=material-java-core'],
            sourceEvidence: [{
              courseId: 'PRO192',
              materialId: 'material-java-core',
              materialTitle: 'Java Core',
              chapter: 'Servlet lifecycle',
              pageStart: 55,
              excerpt: 'The servlet container manages the servlet lifecycle.',
            }],
          },
        ],
      }),
    });
  });
  await page.route('**/api/ai/conversations/conversation-canonical-answer/pinned-messages?*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ messages: [] }),
    });
  });

  await signIn(page);
  await page.getByLabel('Câu hỏi cho AI Tutor').fill(question);
  await page.getByLabel('Câu hỏi cho AI Tutor').press('Enter');

  await expect(page.getByText(answer, { exact: true })).toBeVisible({ timeout: 15000 });
  await expect(page.getByRole('button', { name: /nguồn tham khảo \(1\)/i })).toBeVisible();
  await expect(page.getByText('Java Core · Servlet lifecycle · Trang 55')).toBeVisible();
  await expect(page.getByText('Student memory returned by the incorrect Respond RAG node.')).toHaveCount(0);
});

test('student feature pages use readable page headers', async ({ page }) => {
  await signIn(page);

  const pages = [
    ['/student/quizzes', 'Luyện tập bằng quiz theo tài liệu môn học'],
  ];

  for (const [path, title] of pages) {
    await page.goto(path);
    const header = page.locator('.page-header');
    await expect(header).toBeVisible();
    await expect(header.getByRole('heading', { name: title })).toBeVisible();
    // The sidebar already names the section; no label repeats it above the title.
    await expect(header.locator('.page-header__eyebrow')).toHaveCount(0);
    await expect(header).toHaveCSS('border-radius', '20px');

    const bounds = await header.boundingBox();
    expect(bounds).not.toBeNull();
    expect(bounds.x).toBeGreaterThanOrEqual(0);
    expect(bounds.x + bounds.width).toBeLessThanOrEqual(page.viewportSize().width + 1);
  }

  await page.goto('/student/mentor-review');
  const mentorHeader = page.locator('.mentor-review-page-header');
  await expect(mentorHeader.getByRole('heading', { name: 'Hỗ trợ từ giảng viên' })).toBeVisible();
  await expect(mentorHeader).toContainText('Theo dõi câu hỏi khó');

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(1);

});

test('practice quiz tabs stay inside the viewport and remain navigable', async ({ page }) => {
  await signIn(page);
  await page.goto('/student/quizzes');

  const quizTabs = page.locator('.quiz-tabs');
  await expect(quizTabs).toBeVisible();
  await expect(quizTabs.getByRole('tab')).toHaveCount(4);

  const navBounds = await quizTabs.locator(':scope > .ant-tabs-nav').boundingBox();
  expect(navBounds).not.toBeNull();
  expect(navBounds.x).toBeGreaterThanOrEqual(0);
  expect(navBounds.x + navBounds.width).toBeLessThanOrEqual(page.viewportSize().width + 1);

  const pageOverflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(pageOverflow).toBeLessThanOrEqual(1);

  const guideCard = page.locator('.quiz-guide-card');
  await expect(guideCard).toBeVisible();
  const guideBounds = await guideCard.boundingBox();
  expect(guideBounds).not.toBeNull();
  for (const child of await guideCard.locator('.quiz-step-list > div, .quiz-suggestion-strip button').all()) {
    const childBounds = await child.boundingBox();
    expect(childBounds).not.toBeNull();
    expect(childBounds.x).toBeGreaterThanOrEqual(guideBounds.x - 1);
    expect(childBounds.x + childBounds.width).toBeLessThanOrEqual(guideBounds.x + guideBounds.width + 1);
  }

  await quizTabs.getByRole('tab', { name: /^Lịch sử/ }).click();
  await expect(quizTabs.getByRole('tab', { name: /^Lịch sử/ })).toHaveAttribute('aria-selected', 'true');
});

test('admin routes load their independent feature pages', async ({ page }) => {
  test.setTimeout(90000);
  await signInAsAdmin(page);
  await expect(page.getByRole('heading', { name: 'Tổng quan hệ thống' })).toBeVisible();
  await expect(page.locator('.page-header')).toHaveCSS('border-radius', '20px');

  await page.goto('/admin/users');
  await expect(page).toHaveURL(/\/admin\/users\/students$/);
  await expect(page.getByRole('heading', { name: 'Tài khoản & giảng viên' })).toBeVisible();
  await expect(page.locator('.page-header')).toHaveCSS('border-radius', '20px');

  await page.goto('/admin/academic');
  await expect(page).toHaveURL(/\/admin\/academic\/courses$/);
  await expect(page.getByRole('heading', { name: 'Môn học & lớp học' })).toBeVisible();
  await expect(page.locator('.page-header')).toHaveCSS('border-radius', '20px');

  // Old AI log links open the merged provider page.
  for (const oldPath of ['/admin/ai-logs', '/admin/ai-logs/runtime']) {
    await page.goto(oldPath);
    await expect(page).toHaveURL(/\/admin\/ai-logs\/providers$/);
    await expect(page.getByRole('heading', { name: 'LLM Provider' })).toBeVisible();
  }

  await page.goto('/admin/answer-cache');
  await expect(page.getByRole('heading', { name: 'Quản lý cache câu trả lời AI' })).toBeVisible();
  await expect(page.getByText('Servlet là gì?', { exact: true })).toBeVisible({ timeout: 15000 });

  await page.goto('/admin/reindex');
  await expect(page.getByRole('heading', { name: 'Reindex toàn bộ tài liệu' })).toBeVisible();
  await expect(page).toHaveURL(/\/admin\/reindex$/);
});

test('old admin URLs, trailing slashes, history and unknown paths land on the right page', async ({ page }) => {
  test.setTimeout(90000);
  await signInAsAdmin(page);
  await expect(page.getByRole('heading', { name: 'Tổng quan hệ thống' })).toBeVisible();

  const redirects = [
    ['/admin/review-queue', /\/admin\/dashboard$/],
    ['/admin/academic/semesters', /\/admin\/academic\/courses$/],
    ['/admin/v2', /\/admin\/reindex$/],
    ['/admin/expert-training/', /\/admin\/reindex$/],
    ['/admin/users/', /\/admin\/users\/students$/],
    ['/admin/no-such-page', /\/admin\/dashboard$/],
  ];
  for (const [from, to] of redirects) {
    await page.goto(from);
    await expect(page, from).toHaveURL(to);
  }

  // Each account tab keeps its role through Back/Forward and a reload.
  await page.goto('/admin/users/teachers/');
  await expect(page).toHaveURL(/\/admin\/users\/teachers\/?$/);
  await page.goto('/admin/users/mentors');
  await page.goBack();
  await expect(page).toHaveURL(/\/admin\/users\/teachers\/?$/);
  await page.goForward();
  await expect(page).toHaveURL(/\/admin\/users\/mentors$/);
  await page.reload();
  await expect(page).toHaveURL(/\/admin\/users\/mentors$/);

  // The trace filter comes from the URL, and closing a trace keeps the filter.
  await page.goto('/admin/ai-traces?status=FAILED');
  await expect(page.locator('.admin-ai-traces-filters .ant-segmented-item-selected')).toContainText('Lỗi');
  await expect(page).toHaveURL(/status=FAILED/);
});

test('Ant Design academic controls remain clickable around cards and anchored confirms', async ({ page }) => {
  await signInAsAdmin(page);
  await page.goto('/admin/academic/classes');
  await expect(page).toHaveURL(/\/admin\/academic\/classes$/);
  await expect(page.locator('.admin-academic-tabs')).toBeVisible({ timeout: 10000 });
  const courseSelect = page.locator('.admin-academic-tabs .ant-select').last();
  await courseSelect.click();
  await expect(
    page.locator('.ant-select-dropdown:visible .ant-select-item-option').filter({ hasText: 'PRO192' }),
  ).toBeVisible();
  await page.locator('.ant-select-dropdown:visible .ant-select-item-option').first().click();
  await expect(page.getByText('Loading...', { exact: true })).toHaveCount(0);

  const classActionButton = page.locator(
    '.admin-academic-tabs .entity-action-button',
  ).first();
  await expect(classActionButton).toBeVisible();
  await classActionButton.scrollIntoViewIfNeeded();
  const classActionReceivesHit = await classActionButton.evaluate((button) => {
    const rect = button.getBoundingClientRect();
    const top = document.elementFromPoint(
      rect.left + rect.width / 2,
      rect.top + rect.height / 2,
    );
    return top === button || button.contains(top);
  });
  expect(classActionReceivesHit).toBe(true);
  await classActionButton.click();
  await expect(page.locator('.ant-dropdown:visible')).toBeVisible();
  await page.keyboard.press('Escape');

  await page.goto('/admin/academic/courses');
  await page.locator('.admin-academic-tabs .entity-action-button').first().click();
  await page.locator('.ant-dropdown-menu-item-danger').click();

  const confirmOverlay = page.locator('.app-confirm-overlay');
  await expect(confirmOverlay).toHaveClass(/app-confirm-overlay--anchored/);
  await expect(confirmOverlay).toHaveCSS('pointer-events', 'none');

  // This click used to be intercepted by the transparent full-screen overlay.
  await page.locator('.admin-academic-tabs .ant-card-extra .ant-btn').click();
  await expect(page.locator('.app-confirm-card')).toBeVisible();
  await page.locator('.app-confirm-card__btn').first().click();
  await expect(page.locator('.app-confirm-host')).toHaveCount(0);
});

test('Ant Design academic popups remain usable with reduced motion enabled', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await signInAsAdmin(page);
  await page.goto('/admin/academic/classes');
  await expect(page.locator('.admin-academic-tabs')).toBeVisible({ timeout: 10000 });

  const courseSelect = page.locator('.admin-academic-tabs .ant-select').last();
  await courseSelect.click();

  const dropdown = page.locator('.ant-select-dropdown:visible');
  await expect(dropdown).toBeVisible();
  const dropdownBounds = await dropdown.boundingBox();
  expect(dropdownBounds).not.toBeNull();
  expect(dropdownBounds.x).toBeGreaterThanOrEqual(0);
  expect(dropdownBounds.y).toBeGreaterThanOrEqual(0);
  expect(dropdownBounds.x + dropdownBounds.width).toBeLessThanOrEqual(page.viewportSize().width + 1);
  expect(dropdownBounds.y + dropdownBounds.height).toBeLessThanOrEqual(page.viewportSize().height + 1);

  await dropdown.locator('.ant-select-item-option').first().click();
  await expect(page.getByText('Loading...', { exact: true })).toHaveCount(0);
  const classActionButton = page.locator('.admin-academic-tabs .entity-action-button').first();
  await classActionButton.click();
  await expect(page.locator('.ant-dropdown:visible')).toBeVisible();
});

test('legacy Admin Tutor V2 route redirects to the canonical reindex workspace', async ({ page }) => {
  await signInAsAdmin(page);
  await page.goto('/admin/expert-training');

  await expect(page).toHaveURL(/\/admin\/reindex$/);
  await expect(page.getByRole('heading', { name: 'Reindex toàn bộ tài liệu' })).toBeVisible();

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(1);
});

test('Teacher sees only the task board and Student is denied Tutor V2 routes', async ({ page }) => {
  await signInAsTeacher(page);
  await page.goto('/teacher/expert-training');
  await expect(page).toHaveURL(/\/teacher\/expert-tasks/);
  await expect(page.getByRole('heading', { name: 'Đánh giá bài giảng AI' }).first()).toBeVisible();
  await expect(page.locator('.page-header')).toHaveCSS('border-radius', '20px');
  await expect(page.getByText('Cần làm (0)', { exact: true })).toBeVisible();
  await expect(page.getByRole('tab', { name: 'Phủ kiến thức' })).toHaveCount(0);
  await expect(page.getByRole('tab', { name: 'Đánh giá AI' })).toHaveCount(0);

  await page.evaluate(() => {
    localStorage.clear();
    sessionStorage.clear();
  });
  await page.reload();
  await signIn(page);
  await page.goto('/senior/v2');
  await expect(page.getByText('Không có quyền truy cập', { exact: true })).toBeVisible();
});

test('Teacher can reopen completed student ChatRoom history while Senior has no class chat', async ({ page }) => {
  await page.route('**/api/tutor/escalations/teachers/teacher-1*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        escalations: [{
          id: 'esc-completed',
          userId: 'student-1',
          studentName: 'E2E Student',
          question: 'Em cần xem lại phần giải thích Servlet và JSP.',
          courseId: 'PRO192',
          classId: 'SE1833',
          status: 'COMPLETED',
          chatRoomId: 'room-completed',
          createdAt: '2026-07-24T08:00:00Z',
        }],
      }),
    });
  });
  await page.route('**/api/tutor/answer-reviews/mentor-pending*', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ groups: [], reviews: [] }) });
  });
  await page.route('**/api/chat/history*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        content: [
          { id: 'message-2', senderId: 'teacher-1', senderName: 'E2E Teacher', senderRole: 'MENTOR', content: 'Thầy đã giải thích phần này.', sentAt: '2026-07-24T08:02:00Z' },
          { id: 'message-1', senderId: 'student-1', senderName: 'E2E Student', senderRole: 'USER', content: 'Em chưa hiểu Servlet.', sentAt: '2026-07-24T08:01:00Z' },
        ],
      }),
    });
  });
  await page.route('**/api/chat/detail*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ chatRoomId: 'room-completed', status: 'CLOSED', userName: 'E2E Student' }),
    });
  });
  await page.route('**/api/chat/mark-read', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ status: 'SUCCESS' }) });
  });

  await signInAsTeacher(page);
  await page.goto('/teacher/review-queue');
  await expect(page.getByText('Lịch sử (1)', { exact: true })).toBeVisible();
  await expect(page.getByText('Em chưa hiểu Servlet.', { exact: true })).toBeVisible();
  await expect(page.getByText('Thầy đã giải thích phần này.', { exact: true })).toBeVisible();
  await expect(page.getByLabel('Gửi tin nhắn hỗ trợ')).toHaveCount(0);

  await page.evaluate(() => {
    localStorage.clear();
    sessionStorage.clear();
  });
  await page.reload();
  await signInAsSenior(page);
  await expect(page.getByRole('heading', { name: 'Trung tâm kiểm duyệt chuyên môn' })).toBeVisible();
  await expect(page.getByText('Trao đổi với sinh viên', { exact: true })).toHaveCount(0);
});

test('Teacher review queue keeps long ticket lists independently scrollable', async ({ page }) => {
  const escalations = Array.from({ length: 36 }, (_, index) => ({
    id: `esc-scroll-${index + 1}`,
    userId: `student-${index + 1}`,
    studentName: `Student ${index + 1}`,
    question: index === 0
      ? `Câu hỏi dài cần giảng viên giải thích ${'Servlet JSP '.repeat(45)}`
      : `Câu hỏi hỗ trợ số ${index + 1}`,
    courseId: 'PRO192',
    classId: 'SE1833',
    status: index === 0 ? 'CHAT_ACTIVE' : 'OFFERED',
    createdAt: `2026-07-24T08:${String(index % 60).padStart(2, '0')}:00Z`,
  }));

  await page.route('**/api/tutor/escalations/teachers/teacher-1*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ escalations }),
    });
  });
  await page.route('**/api/tutor/answer-reviews/mentor-pending*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ groups: [], reviews: [] }),
    });
  });

  await signInAsTeacher(page);
  await page.goto('/teacher/review-queue');
  await expect(page.getByText('Cần xử lý (36)', { exact: true })).toBeVisible();

  const ticketList = page.locator('.teacher-support-ticket-list');
  await expect.poll(() => ticketList.evaluate((node) => node.scrollHeight > node.clientHeight)).toBe(true);
  await ticketList.hover();
  await page.mouse.wheel(0, 600);
  await expect.poll(() => ticketList.evaluate((node) => node.scrollTop)).toBeGreaterThan(0);

  if (page.viewportSize().width > 900) {
    const detail = page.locator('.teacher-support-detail');
    await expect.poll(() => detail.evaluate((node) => node.scrollHeight > node.clientHeight)).toBe(true);
    await detail.hover();
    await page.mouse.wheel(0, 500);
    await expect.poll(() => detail.evaluate((node) => node.scrollTop)).toBeGreaterThan(0);
  }

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(1);
});

test('Senior review separates severe feedback, knowledge approval, and history clearly', async ({ page }) => {
  const groups = Array.from({ length: 12 }, (_, index) => ({
    answerFingerprint: `fingerprint-${index + 1}`,
    representativeReviewId: `review-${index + 1}`,
    courseId: 'PRO192',
    classId: 'SE1833',
    question: `Câu hỏi cần Senior kiểm tra số ${index + 1}`,
    answer: `Câu trả lời AI cần đối chiếu số ${index + 1}`,
    queueStatus: 'NEEDS_SENIOR_REVIEW',
    escalationTier: 'SEVERE',
    reviewCount: 2,
    distinctStudentCount: 2,
    averageRating: 1,
    reviews: [],
  }));
  const candidates = Array.from({ length: 3 }, (_, index) => ({
    id: `candidate-${index + 1}`,
    courseId: 'PRO192',
    question: `Candidate question ${index + 1}`,
    content: `Candidate answer ${index + 1}`,
    status: 'PENDING_SENIOR_REVIEW',
    teacherId: `teacher-${index + 1}`,
  }));
  const reviewedCandidates = [
    {
      id: 'candidate-indexed',
      courseId: 'PRO192',
      question: 'Indexed candidate question',
      content: 'Indexed candidate answer',
      status: 'INDEXED',
      reviewerName: 'Senior Reviewer',
      reviewNote: 'Đã đối chiếu giáo trình.',
      reviewedAt: '2026-08-03T08:00:00Z',
    },
    {
      id: 'candidate-rejected',
      courseId: 'PRO192',
      question: 'Rejected candidate question',
      content: 'Rejected candidate answer',
      status: 'REJECTED',
      reviewerName: 'Senior Reviewer',
      rejectionReason: 'Nội dung chưa chính xác.',
      reviewedAt: '2026-08-03T09:00:00Z',
    },
  ];

  await page.route('**/api/tutor/answer-reviews/senior-pending*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ groups, reviews: [] }),
    });
  });
  await page.route('**/api/tutor/escalations/knowledge-candidates?*', async (route) => {
    const url = new URL(route.request().url());
    const responseItems = url.searchParams.get('status') ? candidates : reviewedCandidates;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ candidates: responseItems }),
    });
  });

  await signInAsSenior(page);
  await expect(page.getByRole('heading', { name: 'Trung tâm kiểm duyệt chuyên môn' })).toBeVisible();
  await expect(page.getByText('2 sinh viên phản hồi về cùng câu trả lời AI')).toHaveCount(10);
  await expect(page.getByText('1–10 / 12')).toBeVisible();
  await page.getByRole('button', { name: 'Trang sau' }).click();
  await expect(page.getByText('2 sinh viên phản hồi về cùng câu trả lời AI')).toHaveCount(2);
  await expect(page.getByText('11–12 / 12')).toBeVisible();
  await page.getByRole('button', { name: 'Trang trước' }).click();

  const scrollContainer = page.viewportSize().width > 768
    ? page.locator('.quality-review-page > .answer-review-workspace')
    : page.locator('.quality-review-page');
  await expect.poll(() => scrollContainer.evaluate((node) => node.scrollHeight > node.clientHeight)).toBe(true);

  await page.locator('.quality-review-page .answer-review-list').hover();
  await page.mouse.wheel(0, 1800);
  await expect.poll(() => scrollContainer.evaluate((node) => node.scrollTop)).toBeGreaterThan(0);

  await scrollContainer.evaluate((node) => { node.scrollTop = 0; });
  await page.getByRole('button', { name: /Tri thức chờ duyệt/ }).click();
  await expect(page.getByRole('heading', { name: 'Phê duyệt tri thức cho RAG' })).toBeVisible();
  await expect(page.getByRole('button', { name: /Candidate question 3/ })).toBeVisible();
  await expect(page.getByText('2 sinh viên phản hồi về cùng câu trả lời AI')).toHaveCount(0);
  await page.getByRole('button', { name: /Candidate question 1/ }).click();

  const characterCounterBounds = await page.locator('.candidate-card-item .ant-input-data-count').first().boundingBox();
  const candidateActionsBounds = await page.locator('.candidate-card-item .candidate-actions').first().boundingBox();
  expect(characterCounterBounds).not.toBeNull();
  expect(candidateActionsBounds).not.toBeNull();
  expect(characterCounterBounds.y + characterCounterBounds.height)
    .toBeLessThanOrEqual(candidateActionsBounds.y);

  await page.getByRole('button', { name: /Lịch sử/ }).click();
  await expect(page.getByRole('heading', { name: 'Phản hồi đã xử lý' })).toBeVisible();
  await expect(page.getByRole('button', { name: /Indexed candidate question/ })).toBeVisible();
  await page.getByRole('button', { name: /Rejected candidate question/ }).click();
  await expect(page.getByText('Nội dung chưa chính xác.')).toBeVisible();

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(1);
});

test('admin answer cache actions stay signed in and call canonical APIs', async ({ page }) => {
  let approveCalled = false;
  let disableCalled = false;
  let deleteCalled = false;

  await page.route('**/api/tutor/answer-cache/stats?*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        courseId: 'PRO192',
        total: 1,
        byReviewStatus: { ACTIVE: 1, SENIOR_APPROVED: 0, SENIOR_CORRECTED: 0, DISABLED: 0 },
      }),
    });
  });
  await page.route('**/api/tutor/answer-cache?*', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        count: 1,
        entries: [{
          id: 'cache-1',
          courseId: 'PRO192',
          classId: 'SE1833',
          mode: 'RAG',
          question: 'Servlet là gì?',
          answer: 'Servlet là thành phần xử lý request HTTP trên server.',
          reviewStatus: 'ACTIVE',
          confidence: 0.88,
          semanticReady: true,
          groundingType: 'COURSE_MATERIAL',
          sources: ['material-java-core'],
          createdAt: '2026-08-17T10:00:00Z',
        }],
      }),
    });
  });
  await page.route('**/api/tutor/answer-cache/cache-1/approve', async (route) => {
    approveCalled = true;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ status: 'APPROVED', entry: { id: 'cache-1', reviewStatus: 'SENIOR_APPROVED' } }),
    });
  });
  await page.route('**/api/tutor/answer-cache/cache-1/disable', async (route) => {
    disableCalled = true;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ status: 'DISABLED', entry: { id: 'cache-1', reviewStatus: 'DISABLED' } }),
    });
  });
  await page.route('**/api/tutor/answer-cache/cache-1', async (route) => {
    if (route.request().method() === 'DELETE') {
      deleteCalled = true;
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ status: 'DELETED', cacheId: 'cache-1' }),
      });
      return;
    }
    await route.fallback();
  });

  await signInAsAdmin(page);
  await page.goto('/admin/answer-cache');
  await expect(page.getByRole('heading', { name: 'Quản lý cache câu trả lời AI' })).toBeVisible();
  await expect(page.getByText('Servlet là gì?', { exact: true })).toBeVisible();

  const actionButton = page.locator('.answer-cache-table-card .entity-action-button').first();
  await actionButton.click();
  await page.locator('.ant-dropdown-menu-item').filter({ hasText: 'Xem chi tiết' }).click();
  await expect(page.getByRole('dialog', { name: 'Chi tiết cache' })).toBeVisible();
  await page.locator('.ant-modal-close').click();
  await expect(page.getByRole('dialog', { name: 'Chi tiết cache' })).toHaveCount(0);

  await actionButton.click();
  await page.locator('.ant-dropdown-menu-item').filter({ hasText: 'Duyệt' }).click();
  await page.locator('.app-confirm-card__btn--primary').click();
  await expect.poll(() => approveCalled).toBe(true);
  await expect(page.getByRole('alert').getByText('Đã duyệt cache câu trả lời.')).toBeVisible();
  await expect(page).toHaveURL(/\/admin\/answer-cache$/);

  await actionButton.click();
  await page.locator('.ant-dropdown-menu-item').filter({ hasText: 'Tắt cache' }).click();
  await page.getByRole('button', { name: 'Tắt cache' }).click();
  await expect.poll(() => disableCalled).toBe(true);
  await expect(page).toHaveURL(/\/admin\/answer-cache$/);

  await actionButton.click();
  await page.locator('.ant-dropdown-menu-item').filter({ hasText: 'Xóa entry' }).click();
  await page.locator('.app-confirm-card--danger .app-confirm-card__btn--primary').click();
  await expect.poll(() => deleteCalled).toBe(true);
  await expect(page).toHaveURL(/\/admin\/answer-cache$/);
});
