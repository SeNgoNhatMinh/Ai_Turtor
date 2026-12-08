import { conversationApi } from '../../../services/conversationApi';
import { inClientKeys } from './understandingCheck';

const messageKey = (item) => item?.assistantMessageId || item?.messageId || item?.id;

/**
 * Locks a student's answer to an understanding-check quiz item. The choice is
 * shown at once; the backend grade (or the local key when the turn was never
 * saved) is merged in when it arrives.
 */
export function useUnderstandingCheckAnswer({ activeSessionId, setMessages, getStudentUserId }) {
  return async (message, selectedKey, attempt = {}) => {
    const key = String(selectedKey || '').trim().toUpperCase();
    if (!/^[A-D]$/.test(key)) return undefined;
    const conversationId = message?.conversationId || activeSessionId;
    const messageId = messageKey(message);
    const studentId = getStudentUserId();
    const quiz = attempt?.quiz || {};
    const quizIndex = Number.isInteger(attempt?.quizIndex) ? attempt.quizIndex : 0;

    const localGrade = () => {
      const correctKey = String(quiz.correctKey || '').trim().toUpperCase();
      if (!correctKey) return null;
      return {
        correct: key === correctKey,
        correctKey,
        explanation: quiz.explanation || '',
        messageId: messageId || '',
        attemptId: '',
      };
    };

    const markSelected = () => {
      setMessages((prev) => prev.map((item) => {
        const sameSaved = messageId && messageKey(item) === messageId;
        const sameLocal = message?.clientMessageId && item?.clientMessageId === message.clientMessageId;
        if (!sameSaved && !sameLocal) return item;
        const attempts = Array.isArray(item?.understandingCheckAttempts)
          ? [...item.understandingCheckAttempts] : [];
        const position = attempts.findIndex((entry) => Number(entry?.quizIndex ?? -1) === quizIndex);
        if (position >= 0 && attempts[position]?.selectedKey) return item;
        if (quizIndex === 0 && item?.understandingSelectedKey) return item;
        const entry = {
          quizIndex,
          selectedKey: key,
          answeredAt: new Date().toISOString(),
        };
        if (position >= 0) attempts[position] = { ...attempts[position], ...entry };
        else attempts.push(entry);
        return {
          ...item,
          understandingCheckAttempts: attempts,
          ...(quizIndex === 0 ? {
            understandingSelectedKey: key,
            understandingAnsweredAt: entry.answeredAt,
          } : {}),
        };
      }));
    };

    markSelected();
    if (!conversationId || !messageId || !studentId || message?.personalLlm) {
      return localGrade();
    }

    try {
      const serverResult = await conversationApi.recordUnderstandingCheck(
        conversationId,
        messageId,
        studentId,
        key,
        quizIndex,
        attempt?.selected?.text || '',
      );
      const result = inClientKeys(serverResult, quiz, key);
      setMessages((prev) => prev.map((item) => {
        if (messageKey(item) !== messageId) return item;
        const attempts = (Array.isArray(item?.understandingCheckAttempts)
          ? item.understandingCheckAttempts : [])
          .map((entry) => (Number(entry?.quizIndex ?? -1) === quizIndex
            ? {
              ...entry,
              correct: result?.correct,
              attemptId: result?.attemptId || entry.attemptId || '',
              check: result?.correctKey
                ? { correctKey: result.correctKey, explanation: result.explanation || '' }
                : entry.check || null,
            }
            : entry));
        return {
          ...item,
          understandingCheckAttempts: attempts,
          ...(quizIndex === 0 ? {
            understandingAttemptId: result?.attemptId || item.understandingAttemptId || '',
            understandingCorrect: result?.correct,
          } : {}),
        };
      }));
      return result;
    } catch {
      return localGrade();
    }
  };
}
