import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Button, message } from 'antd';
import { BellRing } from 'lucide-react';
import { confirmAction } from '../../components/common/confirmDialog';
import { getUserFacingError } from '../../services/apiClient';
import { outreachApi } from '../../services/adminManagementApi';
import { formatWait } from './replyTimes';
import { OUTREACH_KEY, canRemind, sentText } from './outreach';
import { STATISTICS_QUERY_ROOT } from './statisticsFormat';

/** Reminds the teacher of one waiting question; once per question in 24 hours. */
export default function RemindTeacherButton({ row, last }) {
  const queryClient = useQueryClient();
  const [saving, setSaving] = useState(false);
  const teacher = row.teacherName || 'giảng viên';

  const send = async () => {
    setSaving(true);
    try {
      await outreachApi.remindTeacher(row.escalationId);
      message.success(`Đã nhắc ${teacher}.`);
    } catch (failure) {
      message.error(getUserFacingError(failure, 'Không nhắc được giảng viên.'));
      // The teacher may have just replied: read the waiting list again.
      if (failure?.status === 409) queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT, 'reply-times'] });
    } finally {
      setSaving(false);
      queryClient.invalidateQueries({ queryKey: OUTREACH_KEY });
    }
  };

  const ask = () => confirmAction({
    title: `Nhắc ${teacher}?`,
    content: `Giảng viên nhận một thông báo ở chuông: ${row.studentName || 'sinh viên'} đã chờ ${formatWait(row.waitedMinutes)}, kèm câu hỏi. Mỗi câu nhắc được một lần trong 24 giờ.`,
    okText: 'Nhắc',
    onOk: send,
  });

  // The teacher took it out of the support inbox without a reply, so a reminder would lead to an empty page.
  if (row.removedByTeacher) return <small className="outreach-note">Giảng viên đã bỏ khỏi hộp hỗ trợ, hãy liên hệ trực tiếp</small>;
  return (
    <>
      {canRemind(last) && (
        <Button size="small" icon={<BellRing size={14} />} loading={saving} onClick={ask} aria-label={`Nhắc ${teacher} trả lời ${row.studentName || 'sinh viên'}`}>
          Nhắc
        </Button>
      )}
      {last && <small className="outreach-note">Đã nhắc {sentText(last)}</small>}
    </>
  );
}
