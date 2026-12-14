import { lazy, Suspense, useEffect, useState } from 'react';
import {
  findMentorRequestForMessage,
  getCanonicalMessageSources,
  getMessageKey,
  getPinTargetId,
} from '../chatMessageUtils';
import AnswerActionBar from './AnswerActionBar';
import AnswerEvidence from './AnswerEvidence';
import TeachingStrategyBadge from './TeachingStrategyBadge';

const withoutLegacyEvidenceAppendix = (answer, evidenceMessage) => {
  const value = String(answer || '');
  const hasEvidenceMetadata = (Array.isArray(evidenceMessage?.sourceEvidence) && evidenceMessage.sourceEvidence.length > 0)
    || (Array.isArray(evidenceMessage?.sources) && evidenceMessage.sources.length > 0);
  if (!hasEvidenceMetadata) return value;
  return value.replace(/\n{1,3}#{1,3}\s*Bằng chứng trích từ tài liệu[\s\S]*$/iu, '').trim();
};
import AnswerFeedbackControls from './AnswerFeedbackControls';
import AnswerImproveSuggestions from './AnswerImproveSuggestions';
import LessonDeepDiveCta from './LessonDeepDiveCta';
import ChatLoadingSteps from './ChatLoadingSteps';
import InlineMentorSupport from './InlineMentorSupport';
import StudentMessageBubble from './StudentMessageBubble';
import RemediationRequestCard from './RemediationRequestCard';
import { uiCopy } from '../../../../constants/uiCopy';
import {
  lessonSuggestionsForMessage,
  parseCurriculumStarterSuggestions,
  resolveChatStudyTip,
  stripCurriculumStarterSection,
} from '../../learning/studySuggestionPrompt';
import { getStudySuggestionKey } from '../../learning/studySuggestionProgress';
import { isAiServiceErrorText, shouldOfferLessonContinuations } from '../../../../utils/errorMessages';
import {
  FINISHED_WORK_REVIEW_LABEL,
  isFinishedWorkReviewQuestion,
} from '../understandingCheck';
import TutorMascot from '../../../../components/common/TutorMascot';
import AmbientLight from '../../../../components/common/AmbientLight';
import { useMarkdownReveal } from '../useMarkdownReveal';
import { streamDraftMarkdown } from '../markdownReveal';
import TtsMessageAction from './TtsMessageAction';
import { useMessageAudio } from '../useMessageAudio';
import VoiceSelector from '../../../tts/components/VoiceSelector';
import { PARTIAL_ANSWER_NOTICE, isPartialAnswer, isUnavailableAnswer } from '../../../../utils/answerStatus';

const AiAnswer = lazy(() => import('../../../../components/AiAnswer'));

// A draft is shown once it has body text: the renderer drops a heading that has
// nothing under it yet, so a heading alone would leave an empty bubble.
const hasDraft = (message) => Boolean(
  message?.pending
  && /\p{L}/u.test(streamDraftMarkdown(message?.streamingAnswer).replace(/^\s*#{1,6}\s.*$/gm, '')),
);

const REMEDIATION_PROMPT_PREFIX = /^Ôn lại sau câu (?:trả lời chưa đúng|kiểm tra chưa có đáp án)\./i;
const REMEDIATION_QUESTION = /^Câu vừa làm:\s*(.+)$/im;

function getRemediationRequest(message) {
  const rawQuestion = String(message?.question || '').trim();
  const isRemediation = message?.interactionType === 'UNDERSTANDING_REMEDIATION'
    || REMEDIATION_PROMPT_PREFIX.test(rawQuestion);
  if (!isRemediation) return null;

  return {
    title: 'Ôn lại câu vừa sai',
    question: String(message?.displayQuestion || rawQuestion.match(REMEDIATION_QUESTION)?.[1] || '')
      .trim(),
    status: 'Lượt ôn tập',
  };
}

function getLearningEventCard(message) {
  const rawQuestion = String(message?.question || '').trim();
  if (message?.interactionType === 'GUIDED_PRACTICE_REVIEW' || isFinishedWorkReviewQuestion(rawQuestion)) {
    return {
      title: message?.displayQuestion || FINISHED_WORK_REVIEW_LABEL,
      question: '',
      status: '',
    };
  }
  return getRemediationRequest(message);
}

// While an answer is being revealed the view follows it, but only if the student
// is already reading near the bottom. Scrolling up to re-read stops the follow.
const FOLLOW_THRESHOLD_PX = 240;

function followRevealIfAtBottom(messagesEndRef) {
  const container = messagesEndRef?.current?.closest('.chat-workspace-messages-container');
  if (!container) return;
  const gap = container.scrollHeight - container.scrollTop - container.clientHeight;
  if (gap > FOLLOW_THRESHOLD_PX) return;
  container.scrollTop = container.scrollHeight;
}

/**
 * The answer while the model is still writing it, fed by the backend stream.
 * Same row and markdown renderer as the finished answer, so the swap to the
 * final text does not move anything.
 */
function StreamingDraftAnswer({ draft, materialSourceMap, messagesEndRef }) {
  const markdown = streamDraftMarkdown(draft);
  useEffect(() => {
    followRevealIfAtBottom(messagesEndRef);
  }, [markdown, messagesEndRef]);
  return (
    <div className="chat-reveal-region is-streaming" aria-busy="true" aria-live="off">
      <Suspense fallback={<div className="chat-stream-plain">{markdown}</div>}>
        <AiAnswer markdown={markdown} streaming sourceMap={materialSourceMap} hideSourceSection />
      </Suspense>
    </div>
  );
}

function StudentLiveAnswer({
  activeSessionId,
  activeSessionMaxTurnsReached,
  classId,
  courseId,
  currentUser,
  escalationId,
  mentorRequest,
  evidenceMessage,
  feedback,
  feedbackIndex,
  handleAnswerAction,
  isPinned,
  isPinning,
  isWelcomeTurn,
  showStudySuggestions,
  learnedSuggestionKeys,
  fallbackStudySuggestions,
  materialSourceMap,
  message,
  messageAudio,
  messageKey,
  messagesEndRef,
  offerLessonContinuations,
  onDownloadSource,
  onOpenSource,
  onLockUnderstandingAnswer,
  onMentorRequestCreated,
  onOpenMentorReview,
  onStudySuggestion,
  lessonActionsLocked = false,
  activeLessonKey = '',
  openSupportCards,
  pathSuggestions,
  setLocalEscalationIds,
  setOpenSupportCards,
  showMentorSupport,
  studentName,
  togglePinnedMessage,
  triggerToast,
  ttsEnabled,
  ttsVoices,
  ttsVoicesLoading,
  onTtsVoiceChange,
  tutorTurnFailed,
  userId,
  voiceId,
}) {
  const fullMarkdown = withoutLegacyEvidenceAppendix(message.answer, evidenceMessage);
  const starterSuggestions = parseCurriculumStarterSuggestions(fullMarkdown);
  // Starters render as clickable suggestions below; drop their text copy.
  const displayMarkdown = starterSuggestions.length > 0
    ? stripCurriculumStarterSection(fullMarkdown)
    : fullMarkdown;
  const reveal = Boolean(message.revealAnswer) && !tutorTurnFailed && !message.canceled;
  const { text: revealedMarkdown, done, finish: finishReveal } = useMarkdownReveal(displayMarkdown, reveal);
  const showTtsAction = ttsEnabled && !message.canceled && Boolean(fullMarkdown.trim());
  const showGeneralActions = !message.canceled && !message.sessionComplete && !isWelcomeTurn;
  const nextStudySuggestions = [
    ...starterSuggestions,
    ...(offerLessonContinuations ? pathSuggestions : []),
    ...(!isWelcomeTurn && Array.isArray(fallbackStudySuggestions)
      ? fallbackStudySuggestions
      : []),
  ];

  const ttsControl = showTtsAction ? (
    <TtsMessageAction
      messageKey={messageKey}
      speech={messageAudio.state}
      onToggle={() => messageAudio.toggle({
        messageKey,
        messageId: message.assistantMessageId || message.messageId || message.id || messageKey,
        courseId,
        classId,
        text: fullMarkdown,
        providerVoiceId: voiceId,
      })}
      onStop={() => messageAudio.stop(messageKey)}
      onSeek={(value) => messageAudio.seek(messageKey, value)}
    >
      <VoiceSelector
        compact
        value={voiceId}
        voices={ttsVoices}
        loading={ttsVoicesLoading}
        onChange={onTtsVoiceChange}
      />
    </TtsMessageAction>
  ) : null;

  useEffect(() => {
    if (!reveal || done) return;
    followRevealIfAtBottom(messagesEndRef);
  }, [done, messagesEndRef, reveal, revealedMarkdown]);

  return (
    <>
      {done && ttsControl && (
        <div className="chat-ai-tts-top">
          {ttsControl}
        </div>
      )}
      {reveal && !done && (
        <button type="button" className="chat-reveal-skip" onClick={finishReveal}>
          Hiện toàn bộ
        </button>
      )}
      <div className="chat-reveal-region" aria-busy={reveal && !done ? 'true' : undefined}>
      <Suspense fallback={<div className="chat-answer-loading">Đang định dạng câu trả lời...</div>}>
        <AiAnswer
          markdown={revealedMarkdown}
          understandingCheck={done ? message.understandingCheck : null}
          understandingAttempts={done ? message.understandingCheckAttempts : []}
          understandingSelectedKey={done ? message.understandingSelectedKey : ''}
          attemptId={message.assistantMessageId || message.messageId || message.id}
          originalQuestion={message.question}
          streaming={reveal && !done}
          sourceMap={materialSourceMap}
          onStudyTipStudy={done ? (text) => onStudySuggestion?.({
            text: resolveChatStudyTip(message.question, text),
            sourceMode: message.mode,
            interactionType: 'SOURCE_BACKED_STUDY_TIP',
            sourceMaterialIds: [...new Set(
              (Array.isArray(message.sourceEvidence) ? message.sourceEvidence : [])
                .map((item) => String(item?.materialId || '').trim())
                .filter(Boolean),
            )],
            sourceChunkIds: [...new Set(
              (Array.isArray(message.sourceEvidence) ? message.sourceEvidence : [])
                .map((item) => String(item?.chunkId || '').trim())
                .filter(Boolean),
            )],
          }) : undefined}
          onLockAnswer={done ? (key, attempt) => (
            onLockUnderstandingAnswer?.(message, key, attempt)
          ) : undefined}
          onSubmitGuidedPractice={done ? (text) => onStudySuggestion?.({
            text,
            guidedPracticeAttempt: true,
          }) : undefined}
          onDownloadSource={onDownloadSource}
          hideSourceSection
        />
      </Suspense>
      </div>
      {done && !message.canceled && isPartialAnswer(message) && (
        <p className="answer-partial-notice" role="note">{PARTIAL_ANSWER_NOTICE}</p>
      )}

      {done && !message.canceled && (
        <TeachingStrategyBadge
          strategy={message.teachingStrategy}
          studentId={currentUser?.userId || currentUser?.id}
          courseId={courseId}
        />
      )}
      {done && (
        <AnswerEvidence
          message={evidenceMessage}
          sourceMap={materialSourceMap}
          onOpenSource={onOpenSource}
        />
      )}
      {done && showStudySuggestions && !message.canceled && isWelcomeTurn
        && starterSuggestions.length > 0 && (
        <AnswerImproveSuggestions
          suggestions={starterSuggestions}
          onStudy={onStudySuggestion}
          sourceMode={message.mode}
          actionsLocked={lessonActionsLocked}
          activeSuggestionKey={activeLessonKey}
          learnedSuggestionKeys={learnedSuggestionKeys}
          heading="Gợi ý học tập"
          hint="Chọn một bài trong tài liệu để bắt đầu học. Bài đã xem được đánh dấu; mức độ hiểu được kiểm tra riêng."
          pageSize={5}
          showMoreLabel="Hiển thị thêm"
          collapseLabel="Ẩn bớt"
          enableSearch
          searchPlaceholder="Tìm bài học…"
        />
      )}
      {done && showStudySuggestions && !message.canceled && !isWelcomeTurn
        && message.answerStatus === 'ROADMAP' && pathSuggestions.length > 0 && (
        <AnswerImproveSuggestions
          suggestions={pathSuggestions}
          onStudy={onStudySuggestion}
          sourceMode={message.mode}
          actionsLocked={lessonActionsLocked}
          activeSuggestionKey={activeLessonKey}
          learnedSuggestionKeys={learnedSuggestionKeys}
          heading="Lộ trình học theo tài liệu"
          hint="Bắt đầu từ bài đầu tiên. Chỉ xem lộ trình chưa tính là đã xem bài hay nắm vững kiến thức."
          pageSize={8}
        />
      )}
      {done && showStudySuggestions && !message.canceled && offerLessonContinuations && !isWelcomeTurn
        && nextStudySuggestions.length === 0 && (
        <LessonDeepDiveCta
          question={message.question}
          answer={message.answer}
          onStudy={onStudySuggestion}
          disabled={lessonActionsLocked}
        />
      )}
      {done && showGeneralActions && (
        <div className="chat-ai-action-row">
          <AnswerActionBar
            message={{
              ...message,
              aiServiceError: tutorTurnFailed,
              retryable: Boolean(message.retryable || tutorTurnFailed),
            }}
            mentorRequestInProgress={showMentorSupport}
            disableRetry={activeSessionMaxTurnsReached}
            onAction={handleAnswerAction}
          />
        </div>
      )}

      {done && !message.canceled && showMentorSupport && (
        <InlineMentorSupport
          message={{ ...message, questionEscalationId: escalationId }}
          escalation={mentorRequest}
          userId={userId}
          studentName={studentName}
          studentEmail={currentUser?.email}
          currentUser={currentUser}
          courseId={courseId}
          classId={classId}
          conversationId={activeSessionId}
          isOpen={Boolean(openSupportCards[messageKey])}
          onOpen={() => setOpenSupportCards((current) => ({ ...current, [messageKey]: true }))}
          onClose={() => setOpenSupportCards((current) => ({ ...current, [messageKey]: false }))}
          onEscalationCreated={(nextId) => {
            setLocalEscalationIds((current) => ({ ...current, [messageKey]: nextId }));
            onMentorRequestCreated?.();
          }}
          onOpenReviewTab={onOpenMentorReview}
          triggerToast={triggerToast}
        />
      )}

      {done && !message.canceled && !isWelcomeTurn && !tutorTurnFailed && (
        <AnswerFeedbackControls
          index={feedbackIndex}
          message={message}
          isPinned={isPinned}
          isFeedbackSubmitting={feedback.isFeedbackSubmitting}
          feedbackOpenIndex={feedback.feedbackOpenIndex}
          feedbackPanelMode={feedback.feedbackPanelMode}
          feedbackAction={feedback.feedbackAction}
          feedbackText={feedback.feedbackText}
          setFeedbackText={feedback.setFeedbackText}
          onTogglePin={() => togglePinnedMessage(message)}
          isPinning={isPinning}
          onHelpful={() => feedback.submitQuickReview(message, 'helpful')}
          onToggleRatingPanel={feedback.toggleRatingPanel}
          onSelectStar={feedback.selectStarRating}
          onOpenFeedback={feedback.openFeedbackForm}
          onCloseFeedback={feedback.closeFeedbackForm}
          onSubmitFeedback={() => feedback.submitFeedback(message)}
        />
      )}
    </>
  );
}

function ChatMessageList({
  activeSessionId,
  activeSessionMaxTurnsReached,
  canChat,
  classId,
  courseId,
  currentUser,
  feedback,
  highlightedMessageKey,
  isAiLoading,
  materialSourceMap,
  mentorRequests = [],
  messages,
  isMessagesLoading = false,
  messagesEndRef,
  onAnswerAction,
  onDownloadSource,
  onOpenSource,
  onOpenMentorReview,
  onMentorRequestCreated,
  onLockUnderstandingAnswer,
  onResendMessage,
  onStudySuggestion,
  learnedSuggestions = [],
  fallbackStudySuggestions = [],
  pinnedMessageIdSet,
  pinningMessageId,
  studentName,
  togglePinnedMessage,
  triggerToast,
  ttsEnabled = true,
  ttsVoices = [],
  ttsVoicesLoading = false,
  onTtsVoiceChange,
  userId,
  voiceId = '',
}) {
  const [openSupportCards, setOpenSupportCards] = useState({});
  const [localEscalationIds, setLocalEscalationIds] = useState({});
  const messageAudio = useMessageAudio(
    `${activeSessionId || ''}:${courseId || ''}:${classId || ''}:${voiceId}`,
  );
  const latestMessage = messages[messages.length - 1];
  const latestSuggestionTurnIndex = latestMessage
    && !latestMessage.pending
    && String(latestMessage.answer || '').trim()
    ? messages.length - 1
    : -1;
  const learnedSuggestionKeys = learnedSuggestions
    .map((suggestion) => getStudySuggestionKey(suggestion))
    .filter(Boolean);
  const activeLessonKey = String(
    messages.find((message) => message?.pending)?.studySuggestionKey || '',
  ).trim();

  const openInlineSupport = (messageKey) => {
    setOpenSupportCards((current) => ({ ...current, [messageKey]: true }));
  };

  const handleAnswerAction = (action) => {
    if (action?.type === 'mentor') {
      const index = messages.indexOf(action.message);
      openInlineSupport(getMessageKey(action.message, index >= 0 ? index : 0));
      return;
    }
    onAnswerAction?.(action);
  };

  return (
    <div className={`chat-workspace-messages-container ${messages.length === 0 ? 'chat-workspace-messages-container--empty' : ''}`}>
      <div className={`chat-workspace-messages-inner ${messages.length === 0 ? 'chat-workspace-messages-inner--empty' : ''}`}>
        {messages.length === 0 ? (
          isMessagesLoading ? (
            <div className="chat-answer-loading" role="status">Đang tải cuộc trò chuyện...</div>
          ) : (
            // Shown only when the course has no curriculum overview to open on.
            <div className="chat-empty-state has-ambient-light">
              <AmbientLight variant="page" />
              <TutorMascot size="lg" className="chat-empty-mascot" />
              <div className="chat-empty-copy">
                <h2>{courseId ? `Hỏi AI Tutor về môn ${courseId}` : 'Hỏi AI Tutor về môn học'}</h2>
                <p>AI Tutor trả lời dựa trên tài liệu của môn và ghi rõ trang tài liệu đã dùng để bạn đối chiếu.</p>
              </div>
              <div className="chat-keyword-tip">
                <strong>{uiCopy.student.chat.keywordTipTitle}</strong>
                <p>{uiCopy.student.chat.keywordTip}</p>
              </div>
            </div>
          )
        ) : (
          messages.map((message, index) => {
            const messageKey = getMessageKey(message, index);
            const evidenceMessage = {
              ...message,
              sources: getCanonicalMessageSources(message, materialSourceMap),
            };
            const pinTargetId = getPinTargetId(message);
            const isPinned = Boolean(pinTargetId && pinnedMessageIdSet.has(pinTargetId));
            const isPinning = Boolean(pinTargetId && pinningMessageId === pinTargetId);
            const existingMentorRequest = findMentorRequestForMessage({
              requests: mentorRequests,
              message,
              conversationId: activeSessionId,
              courseId,
              classId,
            });
            const escalationId = message.questionEscalationId
              || localEscalationIds[messageKey]
              || existingMentorRequest?.id
              || existingMentorRequest?.questionEscalationId;
            const isWelcomeTurn = Boolean(message.proactive) || !String(message.question || '').trim();
            const showMentorSupport = !isWelcomeTurn && Boolean(escalationId || openSupportCards[messageKey]);
            const pathSuggestions = lessonSuggestionsForMessage(message);
            const offerLessonContinuations = shouldOfferLessonContinuations(message);
            const tutorTurnFailed = Boolean(message.aiServiceError
              || isUnavailableAnswer(message)
              || isAiServiceErrorText(message.answer));
            const responseMode = String(message.mode || '').toUpperCase();
            const responseOutcome = String(message.outcome || '').toUpperCase();
            const tutorAnswered = !tutorTurnFailed
              && !message.canceled
              && !message.escalated
              && !message.questionEscalationId
              && responseMode !== 'ESCALATE'
              && responseOutcome !== 'NEEDS_MENTOR';
            const remediationRequest = getLearningEventCard(message);

            return (
                <div
                key={messageKey}
                data-chat-message-key={messageKey}
                className={`chat-message-turn ${highlightedMessageKey === messageKey ? 'chat-message-turn--highlighted' : ''}${message.revealAnswer ? ' chat-message-turn--fresh' : ''}`}
              >
                {String(message.question || '').trim() ? (
                  <div className={`chat-gpt-message-row ${remediationRequest ? 'learning-event' : 'user'}`}>
                    {remediationRequest ? (
                      <RemediationRequestCard
                        title={remediationRequest.title}
                        question={remediationRequest.question}
                        status={remediationRequest.status}
                      />
                    ) : (
                      <StudentMessageBubble
                        canResend={canChat && !isAiLoading && !activeSessionMaxTurnsReached}
                        isPinned={isPinned}
                        onResend={onResendMessage}
                        question={message.question}
                        triggerToast={triggerToast}
                      />
                    )}
                  </div>
                ) : null}

                {(!message.pending || hasDraft(message)) && (
                  <div className="chat-gpt-message-row ai">
                    <div className="chat-gpt-bubble-ai">
                      <div className="chat-gpt-ai-avatar">
                        <TutorMascot size="sm" />
                      </div>
                      <div className="chat-gpt-ai-content">
                        {tutorTurnFailed && (
                          <div className="chat-ai-service-error" role="status">
                            <strong>Mình chưa soạn xong lượt này.</strong>
                            <span>
                              {activeSessionMaxTurnsReached
                                ? 'Câu hỏi này chưa được trả lời. Phía dưới là kết thúc phiên học hôm nay, không phải lỗi hệ thống.'
                                : 'Không phải hết phiên học. Bấm Thử lại giúp mình, hoặc gửi mentor xem xét.'}
                            </span>
                          </div>
                        )}

                        {message.pending && (
                          <StreamingDraftAnswer
                            draft={message.streamingAnswer}
                            materialSourceMap={materialSourceMap}
                            messagesEndRef={messagesEndRef}
                          />
                        )}
                        {!message.pending && !tutorTurnFailed && (
                          <StudentLiveAnswer
                            activeSessionId={activeSessionId}
                            activeSessionMaxTurnsReached={activeSessionMaxTurnsReached}
                            classId={classId}
                            courseId={courseId}
                            currentUser={currentUser}
                            escalationId={escalationId}
                            mentorRequest={existingMentorRequest}
                            evidenceMessage={evidenceMessage}
                            feedback={feedback}
                            feedbackIndex={index}
                            handleAnswerAction={handleAnswerAction}
                            isPinned={isPinned}
                            isPinning={isPinning}
                            isWelcomeTurn={isWelcomeTurn}
                            showStudySuggestions={isWelcomeTurn
                              || (index === latestSuggestionTurnIndex && tutorAnswered)}
                            learnedSuggestionKeys={learnedSuggestionKeys}
                            fallbackStudySuggestions={fallbackStudySuggestions}
                            materialSourceMap={materialSourceMap}
                            message={message}
                            messageAudio={messageAudio}
                            messageKey={messageKey}
                            messagesEndRef={messagesEndRef}
                            offerLessonContinuations={offerLessonContinuations}
                            onDownloadSource={onDownloadSource}
                            onOpenSource={onOpenSource}
                            onLockUnderstandingAnswer={onLockUnderstandingAnswer}
                            onMentorRequestCreated={onMentorRequestCreated}
                            onOpenMentorReview={onOpenMentorReview}
                            onStudySuggestion={onStudySuggestion}
                            lessonActionsLocked={isAiLoading}
                            activeLessonKey={activeLessonKey}
                            openSupportCards={openSupportCards}
                            pathSuggestions={pathSuggestions}
                            setLocalEscalationIds={setLocalEscalationIds}
                            setOpenSupportCards={setOpenSupportCards}
                            showMentorSupport={showMentorSupport}
                            studentName={studentName}
                            togglePinnedMessage={togglePinnedMessage}
                            triggerToast={triggerToast}
                            ttsEnabled={ttsEnabled}
                            ttsVoices={ttsVoices}
                            ttsVoicesLoading={ttsVoicesLoading}
                            onTtsVoiceChange={onTtsVoiceChange}
                            tutorTurnFailed={tutorTurnFailed}
                            userId={userId}
                            voiceId={voiceId}
                          />
                        )}
                      </div>
                    </div>
                  </div>
                )}
              </div>
            );
          })
        )}

        {isAiLoading && !hasDraft(latestMessage) && (
          <div className="chat-gpt-loading">
            <div className="chat-gpt-loading-avatar">
              <TutorMascot size="sm" />
            </div>
            <ChatLoadingSteps retrying={Boolean(latestMessage?.pending && latestMessage?.streamRetrying)} />
          </div>
        )}
        {activeSessionMaxTurnsReached && !isAiLoading && messages.length > 0 && (
          <div className="chat-session-complete-card" role="status">
            <strong>{uiCopy.student.chat.sessionCompleteTitle}</strong>
            <p>{uiCopy.student.chat.sessionComplete}</p>
            <span>{uiCopy.student.chat.sessionCompleteHint}</span>
          </div>
        )}
        <div ref={messagesEndRef} style={{ height: 1 }} />
      </div>
    </div>
  );
}

export default ChatMessageList;
