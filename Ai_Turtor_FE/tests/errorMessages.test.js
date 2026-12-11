import test from 'node:test';
import assert from 'node:assert/strict';
import {
  AI_SERVICE_ERROR_MESSAGE,
  isAiServiceErrorText,
  shouldOfferLessonContinuations,
} from '../src/utils/errorMessages.js';

test('busy tutor notices are treated as failed turns, not study continuations', () => {
  assert.equal(isAiServiceErrorText('Mình đang xử lý hơi chậm một chút. Bạn thử hỏi lại sau vài giây.'), true);
  assert.equal(isAiServiceErrorText('Mình chưa soạn xong ý này từ tài liệu.'), true);
  assert.equal(shouldOfferLessonContinuations({
    question: 'Đào sâu bài 4: Cache L2/L3',
    answer: 'Mình chưa soạn xong ý này từ tài liệu. Bạn bấm Thử lại giúp mình nhé.',
  }), false);
  assert.equal(shouldOfferLessonContinuations({
    question: 'Bắt đầu bài 4: Cache',
    answer: '## Giải thích\nCache giúp CPU đọc dữ liệu nhanh hơn.',
  }), true);
});

test('the backend busy notices in the "Tôi" voice are failed turns too', () => {
  const backendNotices = [
    'Tôi chưa soạn xong ý này từ tài liệu. Bạn bấm Thử lại giúp tôi, hoặc hỏi gọn hơn một ý nhé.',
    'Tôi chưa giảng được phần này lúc này. Bạn thử lại giúp tôi, hoặc gửi mentor nếu cần gấp nhé.',
    'Tôi chưa phân tích xong phần này. Bạn thử gửi lại đoạn code hoặc lỗi cụ thể hơn, hoặc thử lại sau vài giây nhé.',
    'Toi chua soan xong y nay tu tai lieu.',
  ];
  for (const notice of backendNotices) {
    assert.equal(isAiServiceErrorText(notice), true, notice);
    assert.equal(shouldOfferLessonContinuations({ question: 'Servlet là gì?', answer: notice }), false, notice);
  }
  assert.equal(isAiServiceErrorText('## 1. Servlet\nServlet xử lý yêu cầu HTTP trong web container.'), false);
});

test('student-facing service notice does not mention language models or outages', () => {
  assert.doesNotMatch(AI_SERVICE_ERROR_MESSAGE, /mô hình ngôn ngữ|llm|kết nối|hệ thống hỏng/i);
  assert.match(AI_SERVICE_ERROR_MESSAGE, /Thử lại/);
});
