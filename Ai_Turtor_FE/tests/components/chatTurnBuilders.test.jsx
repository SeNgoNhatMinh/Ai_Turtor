import { expect, it } from 'vitest';
import { buildRequestContextPayload } from '../../src/features/student/chat/chatTurnBuilders';

it('routes a naturally phrased numbered lesson through guided teaching', () => {
  const payload = buildRequestContextPayload(
    'Tôi muốn tìm hiểu về Bài 4: Dùng JSP để hiển thị nội dung.',
    {},
  );

  expect(payload.interactionType).toBe('GUIDED_LESSON');
});
