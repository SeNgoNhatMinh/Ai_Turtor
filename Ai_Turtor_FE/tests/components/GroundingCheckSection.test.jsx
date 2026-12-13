import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import GroundingCheckSection from '../../src/features/admin/ai-traces/GroundingCheckSection';
import { groundingSummary, parseVerdictOutput } from '../../src/features/admin/ai-traces/groundingTrace';

// Shaped like the events GroundingReview and GenerationEvidenceLog record.
const verdictOutput = [
  '[C1] Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.',
  '[C2] Servlet do Oracle phát hành năm 2001.',
  '[C3] (exercise) Viết một servlet trả về Hello.',
  '',
  '--- verdict (evidence sha256 abc123def456) ---',
  '{"covered": true, "units": {"C1": "S E1 E2", "C2": "U", "C3": "N"}}',
  '',
  '--- material the lesson was written from ---',
  'worker-1-answer groq/gpt-oss-120b 7998 chars sha256 111',
  'evidence passages the writer did not read: E2',
  'units supported only by passages the writer did not read: C4 (E2)',
].join('\n');

const events = [
  {
    id: 'e1', workerId: 'generation-evidence', stage: 'GENERATION_EVIDENCE', status: 'OUTPUT',
    workerName: 'Tài liệu mô hình viết câu trả lời đã đọc (7998 ký tự; sha256 111)',
    output: 'worker-1-answer ...', createdAt: '2026-12-11T10:00:00',
  },
  {
    id: 'e2', workerId: 'grounding-check-material', stage: 'VERIFY_GROUNDING', status: 'OUTPUT',
    workerName: 'Tài liệu dùng để kiểm tra (3 đoạn truy xuất; 2 đoạn bằng chứng E1–E2; sha256 abc123def456; mô hình viết bài không đọc E2)',
    output: '[E1] ...', createdAt: '2026-12-11T10:00:01',
  },
  {
    id: 'e3', workerId: 'grounding-check', stage: 'VERIFY_GROUNDING', status: 'OUTPUT',
    workerName: 'Kiểm tra câu trả lời bám tài liệu', output: verdictOutput, createdAt: '2026-12-11T10:00:02',
  },
  {
    id: 'e4', workerId: 'grounding-outcome', stage: 'VERIFY_GROUNDING', status: 'OUTPUT',
    workerName: 'Kết quả kiểm tra bám tài liệu',
    output: '{"part":"lesson","outcome":"DELIVER","units":3,"removed":["C2"]}', createdAt: '2026-12-11T10:00:03',
  },
  { id: 'e5', workerId: 'worker-2', stage: 'GENERATE_QUIZ', status: 'SUCCESS', createdAt: '2026-12-11T10:00:04' },
];

describe('grounding check in the trace view', () => {
  it('reads each unit, its verdict and the passages it cites from the recorded output', () => {
    const part = parseVerdictOutput(verdictOutput);

    expect(part.readable).toBe(true);
    expect(part.covered).toBe(true);
    expect(part.fingerprint).toBe('abc123def456');
    expect(part.units).toEqual([
      { id: 'C1', text: 'Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.', support: 'SUPPORTED', evidence: ['E1', 'E2'] },
      { id: 'C2', text: 'Servlet do Oracle phát hành năm 2001.', support: 'UNSUPPORTED', evidence: [] },
      { id: 'C3', text: '(exercise) Viết một servlet trả về Hello.', support: 'NO_CLAIM', evidence: [] },
    ]);
    expect(part.writer).toEqual({ recorded: true, unread: ['E2'], unreadOnly: ['C4 (E2)'] });
  });

  it('shows a failed check as failed, and an unreadable one as unreadable, without guessing', () => {
    expect(parseVerdictOutput('[C1] x\n\n--- verdict (evidence sha256 a1) ---\nFAILED: incomplete JSON\n{"covered"'))
      .toMatchObject({ readable: true, failed: true, problem: 'incomplete JSON' });
    expect(parseVerdictOutput('[C1] x\n\n--- verdict (evidence sha256 a1) ---\n{"covered": tr'))
      .toMatchObject({ readable: false });
    expect(groundingSummary([{ workerId: 'worker-2', stage: 'GENERATE_QUIZ' }])).toBeNull();
  });

  it('summarises the outcome, what the writer and the check read, and every verdict', () => {
    render(<GroundingCheckSection summary={groundingSummary(events)} />);

    expect(screen.getByRole('heading', { name: 'Kiểm chứng' })).toBeVisible();
    expect(screen.getByText('Giao bài')).toBeVisible();
    expect(screen.getByText('bỏ 1/3 đơn vị: C2')).toBeVisible();
    expect(screen.getByText(/Tài liệu mô hình viết câu trả lời đã đọc/)).toBeVisible();
    expect(screen.getByText(/mô hình viết bài không đọc E2\)/)).toBeVisible();
    expect(screen.getByText('Không có trong tài liệu')).toBeVisible();
    expect(screen.getByText('E1, E2')).toBeVisible();
    expect(screen.getByText(/Chỉ được chứng minh bằng đoạn mô hình viết bài không đọc: C4 \(E2\)/)).toBeVisible();
  });
});
