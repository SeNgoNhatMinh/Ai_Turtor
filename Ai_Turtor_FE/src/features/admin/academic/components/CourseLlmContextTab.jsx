import { useCallback, useEffect, useMemo, useState } from 'react';
import { Alert, Button, Card, Input, Modal, Segmented, Select, Space, Tag } from 'antd';
import { Eye, PencilLine, RefreshCw, RotateCcw, Save, SearchCheck } from 'lucide-react';
import { adminAcademicApi } from '../../../../services/adminAcademicApi';
import MarkdownRenderer from '../../../../components/markdown/MarkdownRenderer';
import { getCourseSelectOptions } from '../adminAcademicUtils';
import RichMarkdownEditor from './RichMarkdownEditor';
import './CourseLlmContextTab.css';

const MAX_LENGTH = 12000;

const VERDICT_META = {
  IN_COURSE: { color: 'green', label: 'Thuộc môn học' },
  OUT_OF_SCOPE: { color: 'red', label: 'Ngoài phạm vi · AI từ chối ngay' },
  UNKNOWN: { color: 'default', label: 'Chưa xác định (AI tạm thời không khả dụng)' },
};

const SAMPLE_QUESTIONS = ['chim cánh cụt là gì?', 'cá koi là gì', 'Servlet là gì?'];

function formatDate(value) {
  if (!value) return '';
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? ''
    : new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeStyle: 'short' }).format(date);
}

/**
 * Markdown course context for the AI Tutor's context layer. The LLM reads it
 * to decide, by meaning, whether a student question belongs to the course
 * (and how to read course nicknames) before any material is retrieved.
 */
export default function CourseLlmContextTab({ courses, triggerToast }) {
  const courseOptions = useMemo(() => getCourseSelectOptions(courses), [courses]);
  const [courseId, setCourseId] = useState('');
  const [context, setContext] = useState(null);
  const [markdown, setMarkdown] = useState('');
  const [mode, setMode] = useState('edit');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [question, setQuestion] = useState('');
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState(null);

  useEffect(() => {
    if (courseId || courseOptions.length === 0) return undefined;
    const timer = window.setTimeout(() => setCourseId(courseOptions[0].value), 0);
    return () => window.clearTimeout(timer);
  }, [courseId, courseOptions]);

  const apply = (result) => {
    setContext(result);
    setMarkdown(result?.markdown || '');
  };

  const load = useCallback(async (targetCourseId) => {
    if (!targetCourseId) return;
    setBusy(true);
    try {
      setError('');
      setTestResult(null);
      const result = await adminAcademicApi.getCourseLlmContext(targetCourseId);
      setContext(result);
      setMarkdown(result?.markdown || '');
    } catch (loadError) {
      setError(loadError?.message || 'Không tải được ngữ cảnh môn học.');
    } finally {
      setBusy(false);
    }
  }, []);

  useEffect(() => {
    if (!courseId) return undefined;
    const timer = window.setTimeout(() => load(courseId), 0);
    return () => window.clearTimeout(timer);
  }, [courseId, load]);

  const dirty = context ? markdown !== (context.markdown || '') : false;
  // A generated draft can be saved as is, to pin it for the course.
  const canSave = Boolean(context) && (dirty || !context.saved);

  const save = async () => {
    setBusy(true);
    try {
      setError('');
      apply(await adminAcademicApi.saveCourseLlmContext(courseId, markdown));
      setTestResult(null);
      triggerToast?.(`Đã lưu ngữ cảnh AI cho môn ${courseId}.`);
    } catch (saveError) {
      setError(saveError?.message || 'Không lưu được ngữ cảnh môn học.');
    } finally {
      setBusy(false);
    }
  };

  const reset = () => {
    Modal.confirm({
      title: 'Khôi phục bản nháp tự tạo?',
      content: 'Ngữ cảnh đã lưu của môn này sẽ bị xoá; AI dùng bản nháp tạo từ syllabus và chương tài liệu.',
      okText: 'Khôi phục',
      cancelText: 'Huỷ',
      onOk: async () => {
        try {
          apply(await adminAcademicApi.resetCourseLlmContext(courseId));
          setTestResult(null);
          triggerToast?.('Đã khôi phục bản nháp tự tạo.');
        } catch (resetError) {
          setError(resetError?.message || 'Không khôi phục được bản nháp.');
        }
      },
    });
  };

  const runTest = async (text = question) => {
    const value = String(text || '').trim();
    if (!value || !courseId) return;
    setQuestion(value);
    setTesting(true);
    try {
      setTestResult(await adminAcademicApi.testCourseScope(courseId, value));
    } catch (testError) {
      setTestResult({ verdict: 'UNKNOWN', reason: testError?.message || 'Không kiểm tra được.' });
    } finally {
      setTesting(false);
    }
  };

  const verdict = VERDICT_META[testResult?.verdict] || VERDICT_META.UNKNOWN;

  return (
    <div className="course-llm-context">
      <Card
        title="Ngữ cảnh AI theo môn học"
        extra={(
          <Space wrap>
            <Select
              showSearch
              optionFilterProp="label"
              placeholder="Chọn môn"
              value={courseId || undefined}
              options={courseOptions}
              onChange={setCourseId}
              style={{ minWidth: 260 }}
              aria-label="Môn học"
            />
            <Button icon={<RefreshCw size={15} />} onClick={() => load(courseId)} disabled={!courseId || busy}>
              Tải lại
            </Button>
          </Space>
        )}
      >
        <p className="course-llm-context__intro">
          Trước khi tìm tài liệu, AI Tutor đọc ngữ cảnh này để hiểu câu hỏi theo đúng môn học:
          câu thuộc môn (kể cả cách gọi khác, ví dụ “chim cánh cụt” trong môn Hệ điều hành là Linux)
          được trả lời từ tài liệu; câu ngoài phạm vi bị từ chối ngay, không chuyển giảng viên.
          Chỉ câu thuộc môn mà tài liệu chưa có mới được chuyển cho giảng viên.
        </p>

        {error ? <Alert type="error" showIcon message={error} className="course-llm-context__alert" /> : null}

        <div className="course-llm-context__status">
          {!context ? null : context.saved ? (
            <Tag color="green">
              Đã lưu{context.updatedBy ? ` bởi ${context.updatedBy}` : ''}
              {context.updatedAt ? ` · ${formatDate(context.updatedAt)}` : ''}
            </Tag>
          ) : (
            <Tag color="orange">Bản nháp tự tạo từ syllabus · chưa lưu</Tag>
          )}
          {dirty ? <Tag color="gold">Có thay đổi chưa lưu</Tag> : null}
          <span className="course-llm-context__count">{markdown.length.toLocaleString('vi-VN')} / {MAX_LENGTH.toLocaleString('vi-VN')} ký tự</span>
          <Segmented
            size="small"
            value={mode}
            onChange={setMode}
            options={[
              { value: 'edit', label: <span className="course-llm-context__mode"><PencilLine size={13} /> Soạn</span> },
              { value: 'preview', label: <span className="course-llm-context__mode"><Eye size={13} /> Xem trước</span> },
            ]}
          />
        </div>

        {mode === 'edit' ? (
          <RichMarkdownEditor
            value={markdown}
            onChange={setMarkdown}
            rows={18}
            ariaLabel="Ngữ cảnh môn học (Markdown)"
            placeholder="# Ngữ cảnh môn ..."
          />
        ) : (
          <div className="course-llm-context__preview">
            <MarkdownRenderer markdown={markdown || '_Chưa có nội dung._'} />
          </div>
        )}

        <Space wrap className="course-llm-context__actions">
          <Button
            type="primary"
            icon={<Save size={15} />}
            loading={busy}
            disabled={!courseId || !markdown.trim() || markdown.length > MAX_LENGTH || !canSave}
            onClick={save}
          >
            Lưu ngữ cảnh
          </Button>
          <Button icon={<RotateCcw size={15} />} disabled={!context?.saved || busy} onClick={reset}>
            Khôi phục bản nháp
          </Button>
        </Space>
      </Card>

      <Card title="Thử câu hỏi với ngữ cảnh đã lưu" className="course-llm-context__test">
        <Space.Compact className="course-llm-context__test-input">
          <Input
            value={question}
            onChange={(event) => setQuestion(event.target.value)}
            onPressEnter={() => runTest()}
            placeholder="Nhập câu hỏi của sinh viên…"
            aria-label="Câu hỏi thử"
            maxLength={800}
          />
          <Button type="primary" icon={<SearchCheck size={15} />} loading={testing} disabled={!courseId} onClick={() => runTest()}>
            Kiểm tra
          </Button>
        </Space.Compact>
        <Space wrap size={6} className="course-llm-context__samples">
          {SAMPLE_QUESTIONS.map((sample) => (
            <Button key={sample} size="small" onClick={() => runTest(sample)} disabled={testing || !courseId}>
              {sample}
            </Button>
          ))}
        </Space>
        {dirty ? (
          <p className="course-llm-context__hint">Bản kiểm tra dùng ngữ cảnh đã lưu; hãy lưu trước để thử nội dung mới.</p>
        ) : null}
        {testResult ? (
          <div className="course-llm-context__result" role="status">
            <Tag color={verdict.color}>{verdict.label}</Tag>
            {testResult.interpretedQuestion ? (
              <p><span>AI hiểu là</span>{testResult.interpretedQuestion}</p>
            ) : null}
            {testResult.clarification ? (
              <p><span>AI mở đầu câu trả lời</span>{testResult.clarification}</p>
            ) : null}
            {testResult.reason ? <p><span>Lý do</span>{testResult.reason}</p> : null}
          </div>
        ) : null}
      </Card>
    </div>
  );
}
