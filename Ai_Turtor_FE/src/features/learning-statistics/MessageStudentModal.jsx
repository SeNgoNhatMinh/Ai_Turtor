import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Alert, Input, Modal, message } from 'antd';
import { getUserFacingError } from '../../services/apiClient';
import { outreachApi } from '../../services/adminManagementApi';
import {
  MESSAGE_MAX, OUTREACH_KEY, findSent, sentText, suggestedMessage, useOutreach,
} from './outreach';

/** Mount it only while open: the draft starts again for each student. */
export default function MessageStudentModal({ student, onClose }) {
  const queryClient = useQueryClient();
  const outreach = useOutreach();
  const name = student.studentName || student.studentCode || '';
  const [text, setText] = useState(() => suggestedMessage(name, student.reasons));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const last = findSent(outreach.data?.messages, student.studentId);

  const send = async () => {
    setSaving(true);
    setError('');
    try {
      await outreachApi.messageStudent(student.studentId, text.trim());
      queryClient.invalidateQueries({ queryKey: OUTREACH_KEY });
      message.success(`Đã gửi tin nhắn cho ${name || 'sinh viên'}.`);
      onClose();
    } catch (failure) {
      setError(getUserFacingError(failure, 'Không gửi được tin nhắn.'));
      setSaving(false);
    }
  };

  return (
    <Modal
      open
      title={`Nhắn sinh viên ${name}`.trim()}
      okText="Gửi"
      cancelText="Hủy"
      confirmLoading={saving}
      okButtonProps={{ disabled: !text.trim() }}
      onCancel={onClose}
      onOk={send}
    >
      <p>Tin nhắn hiện ở chuông thông báo của sinh viên. Sinh viên không trả lời lại được ở đây.</p>
      {last && (
        <Alert
          type="info"
          style={{ marginBottom: 12 }}
          title={`Lần nhắn gần nhất: ${sentText(last)}`}
          description={<span style={{ whiteSpace: 'pre-line' }}>{last.text}</span>}
        />
      )}
      <Input.TextArea
        aria-label="Nội dung tin nhắn"
        value={text}
        maxLength={MESSAGE_MAX}
        showCount
        autoSize={{ minRows: 4, maxRows: 10 }}
        style={{ marginBottom: 32 }}
        onChange={(event) => setText(event.target.value)}
      />
      {error && <Alert type="error" showIcon style={{ marginBottom: 12 }} title={error} />}
    </Modal>
  );
}
