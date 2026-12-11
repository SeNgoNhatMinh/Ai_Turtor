import 'answer_status.dart';
import 'teaching_strategy.dart';
import '../../core/utils/json_helpers.dart';
import '../../features/ai_tutor/data/daily_question_quota.dart';
import 'improve_suggestion.dart';
import 'rag_source_evidence.dart';
import 'rag_visual_evidence.dart';

class AiConversation {
  const AiConversation({
    required this.id,
    required this.title,
    this.messageCount = 0,
    this.userQuestionCount = 0,
    this.maxTurnsReached = false,
    this.lastMessageAt,
    this.courseId,
    this.classId,
  });

  final String id;
  final String title;
  final int messageCount;
  final int userQuestionCount;
  final bool maxTurnsReached;
  final DateTime? lastMessageAt;
  final String? courseId;
  final String? classId;

  factory AiConversation.fromJson(Map<String, dynamic> json) {
    return AiConversation(
      id: readId(json, keys: ['id', 'conversationId']),
      title: readString(json, 'title', fallback: 'Cuộc trò chuyện mới'),
      messageCount: (json['messageCount'] as num?)?.toInt() ?? 0,
      userQuestionCount: (json['userQuestionCount'] as num?)?.toInt() ?? 0,
      maxTurnsReached: json['maxTurnsReached'] == true,
      lastMessageAt: parseDateTime(
        json['lastMessageAt'] ?? json['updatedAt'] ?? json['createdAt'],
      ),
      courseId: json['courseId']?.toString(),
      classId: json['classId']?.toString(),
    );
  }
}

class UnderstandingCheckAttemptRecord {
  const UnderstandingCheckAttemptRecord({
    required this.quizIndex,
    this.attemptId,
    this.check,
    this.selectedKey,
    this.correct,
    this.answeredAt,
  });

  final int quizIndex;
  final String? attemptId;
  final Map<String, dynamic>? check;
  final String? selectedKey;
  final bool? correct;
  final DateTime? answeredAt;

  UnderstandingCheckAttemptRecord copyWith({
    String? attemptId,
    Map<String, dynamic>? check,
    String? selectedKey,
    bool? correct,
    DateTime? answeredAt,
  }) {
    return UnderstandingCheckAttemptRecord(
      quizIndex: quizIndex,
      attemptId: attemptId ?? this.attemptId,
      check: check ?? this.check,
      selectedKey: selectedKey ?? this.selectedKey,
      correct: correct ?? this.correct,
      answeredAt: answeredAt ?? this.answeredAt,
    );
  }

  factory UnderstandingCheckAttemptRecord.fromJson(Map<String, dynamic> json) {
    return UnderstandingCheckAttemptRecord(
      quizIndex: (json['quizIndex'] as num?)?.toInt() ?? 0,
      attemptId: json['attemptId']?.toString(),
      check: AiMessage._parseUnderstandingCheck(json['check']),
      selectedKey: AiMessage._parseUnderstandingSelectedKey(
        json['selectedKey'],
      ),
      correct: json['correct'] is bool ? json['correct'] as bool : null,
      answeredAt: parseDateTime(json['answeredAt']),
    );
  }
}

class AiMessage {
  const AiMessage({
    required this.id,
    required this.content,
    required this.isUser,
    this.mode,
    this.confidence,
    this.groundingType,
    this.sources = const [],
    this.sourceEvidence = const [],
    this.visualEvidence = const [],
    this.escalated = false,
    this.pinned = false,
    this.questionEscalationId,
    this.pinnedAt,
    this.conversationId,
    this.createdAt,
    this.improveSuggestions = const [],
    this.hasNextImproveSuggestionsPayload = false,
    this.understandingCheck,
    this.understandingSelectedKey,
    this.understandingCheckAttempts = const [],
    this.codeSnippet,
    this.proactive = false,
    this.teachingStrategy,
    this.answerStatus,
  });

  final String id;
  final String content;
  final bool isUser;
  final String? mode;
  final double? confidence;
  final String? groundingType;
  final List<String> sources;
  final List<RagSourceEvidence> sourceEvidence;
  final List<RagVisualEvidence> visualEvidence;
  final bool escalated;
  final bool pinned;
  final String? questionEscalationId;
  final DateTime? pinnedAt;
  final String? conversationId;
  final DateTime? createdAt;
  final List<ImproveSuggestionItem> improveSuggestions;
  final bool hasNextImproveSuggestionsPayload;
  final Map<String, dynamic>? understandingCheck;
  final String? understandingSelectedKey;
  final List<UnderstandingCheckAttemptRecord> understandingCheckAttempts;
  final String? codeSnippet;
  final bool proactive;
  final TeachingStrategyInfo? teachingStrategy;

  /// Null when the answer was not checked against course material, or was saved before it existed.
  final AnswerStatus? answerStatus;

  AiMessage copyWith({
    bool? pinned,
    bool? escalated,
    DateTime? pinnedAt,
    List<ImproveSuggestionItem>? improveSuggestions,
    bool? hasNextImproveSuggestionsPayload,
    String? content,
    String? conversationId,
    String? questionEscalationId,
    Map<String, dynamic>? understandingCheck,
    String? understandingSelectedKey,
    List<UnderstandingCheckAttemptRecord>? understandingCheckAttempts,
    String? codeSnippet,
    bool? proactive,
    TeachingStrategyInfo? teachingStrategy,
  }) {
    return AiMessage(
      id: id,
      content: content ?? this.content,
      isUser: isUser,
      mode: mode,
      confidence: confidence,
      groundingType: groundingType ?? this.groundingType,
      sources: sources,
      sourceEvidence: sourceEvidence,
      visualEvidence: visualEvidence,
      escalated: escalated ?? this.escalated,
      pinned: pinned ?? this.pinned,
      questionEscalationId: questionEscalationId ?? this.questionEscalationId,
      pinnedAt: pinnedAt ?? this.pinnedAt,
      conversationId: conversationId ?? this.conversationId,
      createdAt: createdAt,
      improveSuggestions: improveSuggestions ?? this.improveSuggestions,
      hasNextImproveSuggestionsPayload:
          hasNextImproveSuggestionsPayload ??
          this.hasNextImproveSuggestionsPayload,
      understandingCheck: understandingCheck ?? this.understandingCheck,
      understandingSelectedKey:
          understandingSelectedKey ?? this.understandingSelectedKey,
      understandingCheckAttempts:
          understandingCheckAttempts ?? this.understandingCheckAttempts,
      codeSnippet: codeSnippet ?? this.codeSnippet,
      proactive: proactive ?? this.proactive,
      teachingStrategy: teachingStrategy ?? this.teachingStrategy,
      answerStatus: answerStatus,
    );
  }

  factory AiMessage.fromJson(Map<String, dynamic> json) {
    final role = json['role']?.toString() ?? json['senderRole']?.toString();
    final isUser =
        role == 'USER' ||
        role == 'STUDENT' ||
        json['isUser'] == true ||
        json['userMessage'] == true;

    final questionEscalationId =
        (json['questionEscalationId'] ?? json['escalationId'])?.toString();
    final mode = json['mode']?.toString();
    final escalated =
        json['escalated'] == true ||
        json['escalationRecommended'] == true ||
        mode == 'ESCALATE' ||
        (questionEscalationId != null && questionEscalationId.isNotEmpty);

    return AiMessage(
      id: readId(json, keys: ['id', 'messageId']),
      content: readString(
        json,
        'content',
        fallback: readString(
          json,
          'message',
          fallback: readString(json, 'answer'),
        ),
      ),
      isUser: isUser,
      mode: mode,
      confidence: _parseConfidence(
        json['confidence'] ?? json['intentConfidence'],
      ),
      groundingType: json['groundingType']?.toString(),
      answerStatus: parseAnswerStatus(json['answerStatus']),
      sources: _parseSources(json['sources'], json['sourceEvidence']),
      sourceEvidence: RagSourceEvidence.fromAiPayload(json),
      visualEvidence: RagVisualEvidence.fromAiPayload(json),
      escalated: escalated,
      questionEscalationId: questionEscalationId,
      pinned: json['pinned'] == true,
      pinnedAt: parseDateTime(json['pinnedAt']),
      conversationId: json['conversationId']?.toString(),
      createdAt: parseDateTime(json['createdAt'] ?? json['timestamp']),
      improveSuggestions: _parseImproveSuggestions(
        json['nextImproveSuggestions'],
      ),
      hasNextImproveSuggestionsPayload: json.containsKey(
        'nextImproveSuggestions',
      ),
      understandingCheck: _parseUnderstandingCheck(json['understandingCheck']),
      understandingSelectedKey: _parseUnderstandingSelectedKey(
        json['understandingSelectedKey'],
      ),
      understandingCheckAttempts: _parseUnderstandingCheckAttempts(
        json['understandingCheckAttempts'],
      ),
      codeSnippet: json['codeSnippet']?.toString(),
      proactive: json['proactive'] == true,
      teachingStrategy: TeachingStrategyInfo.fromMessageJson(json),
    );
  }

  static Map<String, dynamic>? _parseUnderstandingCheck(dynamic value) {
    if (value is! Map) return null;
    return Map<String, dynamic>.from(value);
  }

  static String? _parseUnderstandingSelectedKey(dynamic value) {
    final key = value?.toString().trim().toUpperCase() ?? '';
    return RegExp(r'^[A-D]$').hasMatch(key) ? key : null;
  }

  static List<UnderstandingCheckAttemptRecord> _parseUnderstandingCheckAttempts(
    dynamic value,
  ) {
    if (value is! List) return const [];
    return value
        .whereType<Map>()
        .map(
          (item) => UnderstandingCheckAttemptRecord.fromJson(
            Map<String, dynamic>.from(item),
          ),
        )
        .toList();
  }

  static List<ImproveSuggestionItem> _parseImproveSuggestions(dynamic value) {
    if (value is! List) return const [];
    return ImproveSuggestionItem.actionableChips(
      value
          .whereType<Map>()
          .map(
            (e) => ImproveSuggestionItem.fromJson(Map<String, dynamic>.from(e)),
          )
          .toList(),
    );
  }

  static double? _parseConfidence(dynamic value) {
    if (value == null) return null;
    if (value is num) return value.toDouble();
    return double.tryParse(value.toString());
  }

  static List<String> _parseSources(dynamic value, dynamic sourceEvidence) {
    final parsed = _parseSourceLabels(value);
    if (parsed.isNotEmpty) return parsed;

    if (sourceEvidence is List) {
      return sourceEvidence
          .whereType<Map>()
          .map((e) => RagSourceEvidence.fromJson(Map<String, dynamic>.from(e)))
          .map((e) {
            final page = e.pageLabel;
            if (page != null) return '${e.displayTitle} · $page';
            return e.displayTitle;
          })
          .where((e) => e.isNotEmpty)
          .toList();
    }
    return const [];
  }

  static List<String> _parseSourceLabels(dynamic value) {
    if (value is! List) return [];
    return value.map((e) {
      if (e is Map) {
        return (e['title'] ?? e['name'] ?? e['materialTitle'])?.toString() ??
            e.toString();
      }
      return e.toString();
    }).toList();
  }
}

class AiAnswer {
  const AiAnswer({
    required this.answer,
    this.mode,
    this.confidence,
    this.groundingType,
    this.escalated = false,
    this.conversationId,
    this.questionEscalationId,
    this.sources = const [],
    this.sourceEvidence = const [],
    this.visualEvidence = const [],
    this.assignmentSafetyApplied = false,
    this.weakTopics = const [],
    this.nextImproveSuggestions = const [],
    this.hasNextImproveSuggestionsPayload = false,
    this.userMessageId,
    this.assistantMessageId,
    this.suggestionConsumed = false,
    this.dailyQuota,
    this.understandingCheck,
    this.understandingCheckAttempts = const [],
    this.sessionPhase,
    this.suggestedTopics = const [],
    this.teachingStrategy,
    this.answerStatus,
  });

  final String answer;
  final String? mode;
  final double? confidence;
  final String? groundingType;
  final bool escalated;
  final String? conversationId;
  final String? questionEscalationId;
  final List<String> sources;
  final List<RagSourceEvidence> sourceEvidence;
  final List<RagVisualEvidence> visualEvidence;
  final bool assignmentSafetyApplied;
  final List<String> weakTopics;
  final List<ImproveSuggestionItem> nextImproveSuggestions;
  final bool hasNextImproveSuggestionsPayload;
  final String? userMessageId;
  final String? assistantMessageId;
  final bool suggestionConsumed;
  final DailyQuestionQuota? dailyQuota;
  final Map<String, dynamic>? understandingCheck;
  final List<UnderstandingCheckAttemptRecord> understandingCheckAttempts;
  final String? sessionPhase;
  final List<String> suggestedTopics;
  final TeachingStrategyInfo? teachingStrategy;

  /// Null when the answer was not checked against course material.
  final AnswerStatus? answerStatus;

  factory AiAnswer.fromJson(Map<String, dynamic> json) {
    final questionEscalationId =
        (json['questionEscalationId'] ?? json['escalationId'])?.toString();
    final mode = json['mode']?.toString();
    final escalated =
        json['escalated'] == true ||
        json['escalationRecommended'] == true ||
        mode == 'ESCALATE' ||
        (questionEscalationId != null && questionEscalationId.isNotEmpty);

    return AiAnswer(
      answer: readString(json, 'answer', fallback: readString(json, 'content')),
      mode: mode,
      confidence: AiMessage._parseConfidence(
        json['confidence'] ?? json['intentConfidence'],
      ),
      groundingType: json['groundingType']?.toString(),
      answerStatus: parseAnswerStatus(json['answerStatus']),
      escalated: escalated,
      conversationId: json['conversationId']?.toString(),
      questionEscalationId: questionEscalationId,
      sources: AiMessage._parseSources(json['sources'], json['sourceEvidence']),
      sourceEvidence: RagSourceEvidence.fromAiPayload(json),
      visualEvidence: RagVisualEvidence.fromAiPayload(json),
      assignmentSafetyApplied: json['assignmentSafetyApplied'] == true,
      weakTopics: parseStringList(json['weakTopics']),
      nextImproveSuggestions: AiMessage._parseImproveSuggestions(
        json['nextImproveSuggestions'],
      ),
      hasNextImproveSuggestionsPayload: json.containsKey(
        'nextImproveSuggestions',
      ),
      userMessageId: json['userMessageId']?.toString(),
      assistantMessageId: json['assistantMessageId']?.toString(),
      suggestionConsumed: json['suggestionConsumed'] == true,
      dailyQuota: hasQuotaPayload(json) ? normalizeDailyQuota(json) : null,
      understandingCheck: AiMessage._parseUnderstandingCheck(
        json['understandingCheck'],
      ),
      understandingCheckAttempts: AiMessage._parseUnderstandingCheckAttempts(
        json['understandingCheckAttempts'],
      ),
      sessionPhase: json['sessionPhase']?.toString(),
      suggestedTopics: parseStringList(json['suggestedTopics']),
      teachingStrategy: TeachingStrategyInfo.fromMessageJson(json),
    );
  }
}
