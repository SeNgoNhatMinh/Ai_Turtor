import { useEffect, useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button, Card, Empty, Input, Segmented, Select, Skeleton, Tag } from 'antd';
import { Download, MessageCircleQuestion } from 'lucide-react';
import PageHeader from '../../../components/common/PageHeader';
import { getUserFacingError } from '../../../services/apiClient';
import { asArray } from '../../../services/normalizers';
import { teacherApi } from '../../../services/teacherApi';
import { harnessQualityApi } from '../../../services/harnessQualityApi';
import { uniqueClassScopes } from '../tutoring/teacherTutoringStudents';
import './TeacherOffTopicPage.css';

const STATUS_FILTERS = [
  { value: 'NEW', label: 'Chưa xem' },
  { value: 'IN_COURSE', label: 'Thuộc môn' },
  { value: 'CONFIRMED_OFF_TOPIC', label: 'Ngoài môn' },
  { value: 'IGNORED', label: 'Bỏ qua' },
  { value: '', label: 'Tất cả' },
];
const STATUS_TAGS = {
  NEW: { color: 'gold', label: 'Chưa xem' },
  IN_COURSE: { color: 'green', label: 'Thuộc môn, đã trả lời' },
  CONFIRMED_OFF_TOPIC: { color: 'default', label: 'Đúng là ngoài môn' },
  IGNORED: { color: 'default', label: 'Bỏ qua' },
};

function formatWhen(value) {
  const date = Array.isArray(value)
    ? new Date(value[0], (value[1] || 1) - 1, value[2] || 1, value[3] || 0, value[4] || 0)
    : new Date(value || 0);
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('vi-VN');
}

function OffTopicItem({ item, onReview, saving }) {
  const [answering, setAnswering] = useState(false);
  const [answer, setAnswer] = useState(item.teacherAnswer || '');
  const tag = STATUS_TAGS[item.status] || STATUS_TAGS.NEW;

  return (
    <Card size="small" className="offtopic-item">
      <div className="offtopic-item-head">
        <Tag color={tag.color}>{tag.label}</Tag>
        <span className="offtopic-when">{formatWhen(item.createdAt)}</span>
      </div>
      <p className="offtopic-label">Câu hỏi của sinh viên</p>
      <p className="offtopic-question">{item.question}</p>
      <p className="offtopic-label">AI Tutor đã trả lời</p>
      <p className="offtopic-reply">{item.reply}</p>
      {item.reason && <p className="offtopic-reason">Lý do hệ thống: {item.reason}</p>}
      {item.teacherAnswer && !answering && (
        <>
          <p className="offtopic-label">Câu trả lời của giảng viên</p>
          <p className="offtopic-answer">{item.teacherAnswer}</p>
        </>
      )}
      {answering && (
        <div className="offtopic-answer-box">
          <Input.TextArea
            rows={4}
            value={answer}
            onChange={(event) => setAnswer(event.target.value)}
            placeholder="Câu hỏi này thuộc môn: viết câu trả lời đúng để đưa vào dữ liệu."
          />
          <div className="offtopic-actions">
            <Button
              type="primary"
              loading={saving}
              disabled={!answer.trim()}
              onClick={() => onReview(item.id, { status: 'IN_COURSE', answer })}
            >
              Lưu câu trả lời
            </Button>
            <Button onClick={() => setAnswering(false)}>Hủy</Button>
          </div>
        </div>
      )}
      {!answering && (
        <div className="offtopic-actions">
          <Button loading={saving} onClick={() => onReview(item.id, { status: 'CONFIRMED_OFF_TOPIC' })}>
            Đúng là ngoài môn
          </Button>
          <Button type="primary" onClick={() => setAnswering(true)}>
            Thuộc môn, trả lời
          </Button>
          <Button type="text" loading={saving} onClick={() => onReview(item.id, { status: 'IGNORED' })}>
            Bỏ qua
          </Button>
        </div>
      )}
    </Card>
  );
}

export default function TeacherOffTopicPage({ teacherId, courseId, setCourseId, triggerToast }) {
  const queryClient = useQueryClient();
  const [status, setStatus] = useState('NEW');

  const classesQuery = useQuery({
    queryKey: ['teacher', 'classes', teacherId],
    queryFn: async ({ signal }) => asArray(
      await teacherApi.getClassSections(teacherId, { signal }),
      'classes', 'classSections', 'content',
    ),
    enabled: Boolean(teacherId),
    staleTime: 60_000,
  });
  const courseOptions = useMemo(() => {
    const seen = new Set();
    return uniqueClassScopes(classesQuery.data || [])
      .filter((scope) => !seen.has(scope.courseId) && seen.add(scope.courseId))
      .map((scope) => ({ value: scope.courseId, label: scope.courseId }));
  }, [classesQuery.data]);

  useEffect(() => {
    if (!courseOptions.length) return;
    if (!courseId || !courseOptions.some((option) => option.value === courseId)) {
      setCourseId?.(courseOptions[0].value);
    }
  }, [courseId, courseOptions, setCourseId]);

  const listKey = ['teacher', 'off-topic', courseId, status];
  const listQuery = useQuery({
    queryKey: listKey,
    queryFn: async ({ signal }) => asArray(
      await harnessQualityApi.listOffTopic(courseId, status, { signal }), 'questions',
    ),
    enabled: Boolean(courseId),
  });

  const review = useMutation({
    mutationFn: ({ id, body }) => harnessQualityApi.reviewOffTopic(id, body),
    onSuccess: () => {
      triggerToast?.('Đã lưu đánh giá.', 'success');
      queryClient.invalidateQueries({ queryKey: ['teacher', 'off-topic', courseId] });
    },
    onError: (error) => triggerToast?.(getUserFacingError(error, 'Không lưu được đánh giá.'), 'error'),
  });

  const exportCsv = async () => {
    try {
      const blob = await harnessQualityApi.exportOffTopicCsv(courseId);
      const url = window.URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `off-topic-answers-${courseId}.csv`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
    } catch (error) {
      triggerToast?.(getUserFacingError(error, 'Không xuất được file.'), 'error');
    }
  };

  const items = listQuery.data || [];

  return (
    <div className="portal-section offtopic-page">
      <PageHeader
        eyebrow="AI Harness"
        title="Câu hỏi ngoài môn"
        description="Các câu hỏi AI Tutor đã từ chối vì ngoài môn. Kiểm tra lại: câu nào thật ra thuộc môn thì viết câu trả lời để làm dữ liệu."
      />
      <div className="offtopic-toolbar">
        <Select
          className="offtopic-course"
          value={courseId || undefined}
          options={courseOptions}
          onChange={(value) => setCourseId?.(value)}
          placeholder="Chọn môn"
          loading={classesQuery.isPending}
        />
        <Segmented value={status} options={STATUS_FILTERS} onChange={setStatus} />
        <Button icon={<Download size={15} />} onClick={exportCsv} disabled={!courseId}>
          Xuất dữ liệu trả lời (CSV)
        </Button>
      </div>
      {listQuery.isPending && courseId ? (
        <Skeleton active paragraph={{ rows: 6 }} />
      ) : items.length === 0 ? (
        <Empty
          image={<MessageCircleQuestion size={40} />}
          description={listQuery.error
            ? getUserFacingError(listQuery.error, 'Không tải được danh sách.')
            : 'Không có câu hỏi nào trong mục này.'}
        />
      ) : (
        <div className="offtopic-list">
          {items.map((item) => (
            <OffTopicItem
              key={`${item.id}-${item.status}`}
              item={item}
              saving={review.isPending && review.variables?.id === item.id}
              onReview={(id, body) => review.mutate({ id, body })}
            />
          ))}
        </div>
      )}
    </div>
  );
}
