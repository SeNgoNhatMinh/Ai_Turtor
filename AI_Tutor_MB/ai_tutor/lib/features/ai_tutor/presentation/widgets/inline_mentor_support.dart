import 'package:flutter/material.dart';
import 'package:flutter_hooks/flutter_hooks.dart';
import 'package:gap/gap.dart';
import 'package:go_router/go_router.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../../core/network/exceptions.dart';
import '../../../../core/router/routes.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_tokens.dart';
import '../../../../shared/models/escalation.dart';
import '../../../../shared/widgets/widgets.dart';
import '../../../escalation/application/escalation_controller.dart';
import '../../../escalation/data/mentor_support.dart';

/// Thẻ "Hỗ trợ từ giảng viên" ngay dưới câu trả lời AI — bản mobile của
/// `InlineMentorSupport` + `StudentMentorFlow` trên web:
/// gửi câu hỏi → chọn giảng viên → trao đổi → nhận phản hồi, không rời
/// khỏi cuộc trò chuyện.
class InlineMentorSupportCard extends HookConsumerWidget {
  const InlineMentorSupportCard({
    super.key,
    required this.question,
    required this.isOpen,
    required this.onOpen,
    required this.onClose,
    required this.onSubmit,
    this.escalationId,
    this.existingRequest,
    this.courseCode,
    this.classLabel,
    this.submitting = false,
    this.canSubmit = true,
  });

  final String question;
  final String? escalationId;
  final EscalationHistoryItem? existingRequest;
  final String? courseCode;
  final String? classLabel;
  final bool isOpen;
  final VoidCallback onOpen;
  final VoidCallback onClose;
  final VoidCallback onSubmit;
  final bool submitting;
  final bool canSubmit;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textTheme = Theme.of(context).textTheme;
    final id = escalationId?.trim() ?? '';
    final alreadySent = id.isNotEmpty;

    // Chỉ tải chi tiết khi thẻ đang mở, giống web (`enabled: isOpen`).
    final detail = alreadySent && isOpen
        ? ref.watch(escalationDetailControllerProvider(id))
        : null;
    final ticket = alreadySent
        ? (detail?.valueOrNull?.merge(existingRequest) ??
              existingRequest ??
              EscalationHistoryItem(
                id: id,
                status: 'PENDING_OFFER',
                originalQuestion: question,
              ))
        : null;
    final answered = ticket != null && isAnsweredTicket(ticket);
    final currentStep = answered ? 2 : (alreadySent ? 1 : 0);
    final subtitle = answered
        ? 'Giảng viên đã phản hồi câu hỏi của bạn.'
        : alreadySent
        ? 'Theo dõi yêu cầu và tiếp tục trao đổi với giảng viên.'
        : 'Cần giải thích thêm? Gửi câu hỏi này tới giảng viên.';

    return Semantics(
      container: true,
      label: 'Hỗ trợ từ giảng viên cho câu hỏi này',
      child: Container(
        padding: const EdgeInsets.all(Insets.md),
        decoration: BoxDecoration(
          color: AppColors.card,
          borderRadius: BorderRadius.circular(Radii.lg),
          border: Border.all(color: AppColors.borderHairline),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Padding(
                  padding: EdgeInsets.only(top: 2),
                  child: Icon(
                    LucideIcons.graduationCap,
                    size: 20,
                    color: AppColors.textPrimary,
                  ),
                ),
                const Gap(Insets.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Hỗ trợ từ giảng viên',
                        style: textTheme.titleSmall?.copyWith(
                          fontWeight: FontWeight.w700,
                          color: AppColors.textPrimary,
                        ),
                      ),
                      const Gap(2),
                      Text(
                        subtitle,
                        style: textTheme.bodySmall?.copyWith(
                          color: AppColors.textSecondary,
                        ),
                      ),
                    ],
                  ),
                ),
                if (isOpen)
                  IconButton(
                    tooltip: 'Thu gọn hỗ trợ từ giảng viên',
                    visualDensity: VisualDensity.compact,
                    onPressed: onClose,
                    icon: const Icon(LucideIcons.x, size: 18),
                  ),
              ],
            ),
            const Gap(Insets.md),
            if (!isOpen)
              Wrap(
                spacing: Insets.sm,
                runSpacing: Insets.sm,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  if (ticket != null)
                    StatusPill(
                      domain: 'escalation',
                      value: getSupportTicketStatus(ticket),
                    ),
                  FptButton(
                    label: 'Xem hỗ trợ',
                    size: FptButtonSize.sm,
                    variant: FptButtonVariant.secondary,
                    onPressed: onOpen,
                  ),
                  if (alreadySent)
                    FptButton(
                      label: 'Mở ticket',
                      icon: LucideIcons.arrowUpRight,
                      size: FptButtonSize.sm,
                      variant: FptButtonVariant.ghost,
                      onPressed: () =>
                          context.push(AppRoutes.studentSupport(ticketId: id)),
                    ),
                ],
              )
            else ...[
              _SupportSteps(currentStep: currentStep),
              const Gap(Insets.md),
              _QuestionBox(
                question: question,
                courseCode: ticket?.courseId ?? courseCode,
                classLabel: ticket?.classId ?? classLabel,
              ),
              const Gap(Insets.md),
              if (!alreadySent) ...[
                Text(
                  'Giảng viên sẽ xem câu hỏi cùng câu trả lời AI để hỗ trợ bạn. '
                  'Sau khi gửi, hãy chọn giảng viên để bắt đầu trao đổi.',
                  style: textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                    height: 1.4,
                  ),
                ),
                const Gap(Insets.md),
                FptButton(
                  label: 'Gửi yêu cầu hỗ trợ',
                  icon: LucideIcons.send,
                  variant: FptButtonVariant.brand,
                  expand: true,
                  loading: submitting,
                  onPressed: canSubmit && !submitting ? onSubmit : null,
                ),
              ] else ...[
                // Wrap, not Row: a long status label ("Đang tìm người hỗ
                // trợ") plus the button is wider than a narrow phone card.
                Wrap(
                  alignment: WrapAlignment.spaceBetween,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  spacing: Insets.sm,
                  runSpacing: Insets.sm,
                  children: [
                    StatusPill(
                      domain: 'escalation',
                      value: getSupportTicketStatus(ticket!),
                    ),
                    FptButton(
                      label: 'Mở ticket',
                      icon: LucideIcons.arrowUpRight,
                      size: FptButtonSize.sm,
                      variant: FptButtonVariant.ghost,
                      onPressed: () =>
                          context.push(AppRoutes.studentSupport(ticketId: id)),
                    ),
                  ],
                ),
                const Gap(Insets.sm),
                if (detail != null && detail.isLoading && !detail.hasValue)
                  const Padding(
                    padding: EdgeInsets.symmetric(vertical: Insets.md),
                    child: Center(
                      child: SizedBox.square(
                        dimension: 20,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      ),
                    ),
                  )
                else if (getMentorAnswer(ticket).isNotEmpty)
                  _MentorAnswer(answer: getMentorAnswer(ticket))
                else if ((ticket.chatRoomId ?? '').trim().isNotEmpty)
                  _ContinueChat(
                    chatRoomId: ticket.chatRoomId!.trim(),
                    mentorName: getAssignedMentor(ticket),
                  )
                else if (canOpenMentorOffer(ticket))
                  _MentorSelection(escalationId: id)
                else if (!answered)
                  Text(
                    'Yêu cầu này đã đóng.',
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                    ),
                  ),
              ],
            ],
          ],
        ),
      ),
    );
  }
}

class _SupportSteps extends StatelessWidget {
  const _SupportSteps({required this.currentStep});

  final int currentStep;

  static const _labels = ['Gửi câu hỏi', 'Trao đổi', 'Nhận phản hồi'];

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Semantics(
      label:
          'Tiến trình hỗ trợ: bước ${currentStep + 1} trên 3, ${_labels[currentStep]}',
      excludeSemantics: true,
      child: Row(
        children: [
          for (var i = 0; i < _labels.length; i++)
            Expanded(
              child: Row(
                children: [
                  Container(
                    width: 22,
                    height: 22,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: i <= currentStep
                          ? AppColors.loginAccent
                          : AppColors.raised,
                    ),
                    child: i < currentStep
                        ? const Icon(
                            LucideIcons.check,
                            size: 13,
                            color: Colors.white,
                          )
                        : Text(
                            '${i + 1}',
                            style: textTheme.labelSmall?.copyWith(
                              fontWeight: FontWeight.w700,
                              color: i <= currentStep
                                  ? Colors.white
                                  : AppColors.textSecondary,
                            ),
                          ),
                  ),
                  const Gap(Insets.xs),
                  Flexible(
                    child: Text(
                      _labels[i],
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: textTheme.labelSmall?.copyWith(
                        fontWeight: i == currentStep
                            ? FontWeight.w700
                            : FontWeight.w500,
                        color: i <= currentStep
                            ? AppColors.textPrimary
                            : AppColors.textTertiary,
                      ),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

class _QuestionBox extends HookWidget {
  const _QuestionBox({
    required this.question,
    this.courseCode,
    this.classLabel,
  });

  final String question;
  final String? courseCode;
  final String? classLabel;

  static const _collapsedLines = 6;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final expanded = useState(false);
    final text = question.trim().isEmpty
        ? 'Không có nội dung câu hỏi.'
        : question.trim();
    final style = textTheme.bodyMedium?.copyWith(
      color: AppColors.textPrimary,
      height: 1.45,
    );
    final course = courseCode?.trim() ?? '';
    final classText = classLabel?.trim() ?? '';

    return Container(
      padding: const EdgeInsets.all(Insets.md),
      decoration: BoxDecoration(
        color: AppColors.canvas,
        borderRadius: BorderRadius.circular(Radii.md),
        border: Border.all(color: AppColors.borderHairline),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Câu hỏi cần hỗ trợ',
            style: textTheme.labelMedium?.copyWith(
              fontWeight: FontWeight.w700,
              color: AppColors.textSecondary,
            ),
          ),
          const Gap(Insets.xs),
          // Câu hỏi dài (vd. cả bài quiz) được thu gọn để không chiếm hết
          // màn hình chat; bấm "Xem thêm" để đọc đủ.
          LayoutBuilder(
            builder: (context, constraints) {
              final painter = TextPainter(
                text: TextSpan(text: text, style: style),
                maxLines: _collapsedLines,
                textDirection: Directionality.of(context),
                textScaler: MediaQuery.textScalerOf(context),
              )..layout(maxWidth: constraints.maxWidth);
              final overflows = painter.didExceedMaxLines;
              painter.dispose();
              return Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    text,
                    style: style,
                    maxLines: expanded.value ? null : _collapsedLines,
                    overflow: expanded.value
                        ? TextOverflow.visible
                        : TextOverflow.ellipsis,
                  ),
                  if (overflows)
                    TextButton(
                      style: TextButton.styleFrom(
                        padding: EdgeInsets.zero,
                        minimumSize: const Size(0, 36),
                        foregroundColor: AppColors.loginAccent,
                      ),
                      onPressed: () => expanded.value = !expanded.value,
                      child: Text(expanded.value ? 'Thu gọn' : 'Xem thêm'),
                    ),
                ],
              );
            },
          ),
          if (course.isNotEmpty || classText.isNotEmpty) ...[
            const Gap(Insets.sm),
            Wrap(
              spacing: Insets.sm,
              runSpacing: Insets.xs,
              children: [
                if (course.isNotEmpty) _MetaChip(label: 'Môn $course'),
                if (classText.isNotEmpty) _MetaChip(label: 'Lớp $classText'),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _MetaChip extends StatelessWidget {
  const _MetaChip({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: Insets.sm, vertical: 2),
      decoration: BoxDecoration(
        color: AppColors.raised,
        borderRadius: BorderRadius.circular(Radii.full),
      ),
      child: Text(
        label,
        style: Theme.of(
          context,
        ).textTheme.labelSmall?.copyWith(color: AppColors.textSecondary),
      ),
    );
  }
}

class _MentorAnswer extends StatelessWidget {
  const _MentorAnswer({required this.answer});

  final String answer;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(Insets.md),
      decoration: BoxDecoration(
        color: AppColors.successBg,
        borderRadius: BorderRadius.circular(Radii.md),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Phản hồi từ giảng viên',
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              fontWeight: FontWeight.w700,
              color: AppColors.textPrimary,
            ),
          ),
          const Gap(Insets.xs),
          AiMarkdownBody(data: answer),
        ],
      ),
    );
  }
}

class _ContinueChat extends StatelessWidget {
  const _ContinueChat({required this.chatRoomId, required this.mentorName});

  final String chatRoomId;
  final String mentorName;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          mentorName.isEmpty
              ? 'Cuộc trao đổi với giảng viên đang mở.'
              : 'Bạn đang trao đổi với giảng viên $mentorName.',
          style: Theme.of(
            context,
          ).textTheme.bodySmall?.copyWith(color: AppColors.textSecondary),
        ),
        const Gap(Insets.sm),
        FptButton(
          label: 'Tiếp tục trao đổi',
          icon: LucideIcons.messagesSquare,
          variant: FptButtonVariant.brand,
          expand: true,
          onPressed: () => context.push(AppRoutes.liveChat(chatRoomId)),
        ),
      ],
    );
  }
}

/// Bản mobile của `StudentMentorFlow` (web): tải danh sách giảng viên phù hợp,
/// cho chọn một người rồi mở phòng trao đổi.
class _MentorSelection extends HookConsumerWidget {
  const _MentorSelection({required this.escalationId});

  final String escalationId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textTheme = Theme.of(context).textTheme;
    final offer = ref.watch(escalationOfferControllerProvider(escalationId));
    final selectedId = useState<String?>(null);
    final selecting = useState(false);

    Future<void> choose(MentorCandidate mentor) async {
      if (selecting.value) return;
      selecting.value = true;
      try {
        final roomId = await ref
            .read(escalationOfferControllerProvider(escalationId).notifier)
            .selectMentor(mentor.id);
        ref.invalidate(escalationDetailControllerProvider(escalationId));
        ref.invalidate(escalationHistoryControllerProvider);
        if (!context.mounted) return;
        if (roomId.isEmpty) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(
              content: Text('Không thể kết nối với giáo viên này.'),
            ),
          );
          return;
        }
        context.push(
          AppRoutes.liveChat(
            roomId,
            mentorId: mentor.id,
            mentorOnline: mentor.online,
          ),
        );
      } catch (error) {
        if (!context.mounted) return;
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(describeError(error))));
      } finally {
        if (context.mounted) selecting.value = false;
      }
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          'Chọn giáo viên cho câu hỏi này',
          style: textTheme.titleSmall?.copyWith(
            fontWeight: FontWeight.w700,
            color: AppColors.textPrimary,
          ),
        ),
        const Gap(2),
        Text(
          'Hệ thống ưu tiên giáo viên phụ trách lớp. Bạn có thể gửi yêu cầu '
          'cho cả giáo viên đang online hoặc offline.',
          style: textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            height: 1.4,
          ),
        ),
        const Gap(Insets.sm),
        offer.when(
          loading: () => Padding(
            padding: const EdgeInsets.symmetric(vertical: Insets.md),
            child: Row(
              children: [
                const SizedBox.square(
                  dimension: 16,
                  child: CircularProgressIndicator(strokeWidth: 2),
                ),
                const Gap(Insets.sm),
                Expanded(
                  child: Text(
                    'Đang tìm giáo viên phụ trách môn và lớp này...',
                    style: textTheme.bodySmall,
                  ),
                ),
              ],
            ),
          ),
          error: (error, _) => _EmptyMentors(
            message: describeError(error),
            actionLabel: 'Thử lại',
            onAction: () =>
                ref.invalidate(escalationOfferControllerProvider(escalationId)),
          ),
          data: (data) {
            if (data.hasActiveChat) {
              return _ContinueChat(
                chatRoomId: data.activeChatRoomId!,
                mentorName: '',
              );
            }
            if (data.mentors.isEmpty) {
              return _EmptyMentors(
                message:
                    'Hiện chưa có giáo viên hoạt động phù hợp với môn và lớp này.',
                actionLabel: 'Kiểm tra lại',
                onAction: () => ref.invalidate(
                  escalationOfferControllerProvider(escalationId),
                ),
              );
            }
            final effectiveId =
                data.mentors.any((m) => m.id == selectedId.value)
                ? selectedId.value!
                : data.mentors.first.id;
            final selected = data.mentors.firstWhere(
              (m) => m.id == effectiveId,
            );
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                for (final mentor in data.mentors)
                  _MentorOption(
                    mentor: mentor,
                    selected: mentor.id == effectiveId,
                    onTap: selecting.value
                        ? null
                        : () => selectedId.value = mentor.id,
                  ),
                if (!selected.online) ...[
                  const Gap(Insets.xs),
                  Text(
                    '${selected.fullName.isEmpty ? 'Giáo viên này' : selected.fullName} '
                    'đang offline. Yêu cầu vẫn sẽ được gửi đúng giảng viên và '
                    'họ có thể phản hồi khi quay lại.',
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                      height: 1.4,
                    ),
                  ),
                ],
                const Gap(Insets.md),
                FptButton(
                  label: selected.online
                      ? 'Bắt đầu trao đổi'
                      : 'Gửi yêu cầu đến giảng viên',
                  icon: LucideIcons.messagesSquare,
                  variant: FptButtonVariant.brand,
                  expand: true,
                  loading: selecting.value,
                  onPressed: selecting.value ? null : () => choose(selected),
                ),
              ],
            );
          },
        ),
      ],
    );
  }
}

class _MentorOption extends StatelessWidget {
  const _MentorOption({
    required this.mentor,
    required this.selected,
    required this.onTap,
  });

  final MentorCandidate mentor;
  final bool selected;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final name = mentor.fullName.isEmpty ? 'Giáo viên' : mentor.fullName;
    final details = <String>[
      if (mentor.rating != null) '★ ${mentor.rating!.toStringAsFixed(1)}',
      if (mentor.responseTimeMinutes != null)
        'phản hồi khoảng ${mentor.responseTimeMinutes} phút',
    ].join(' · ');

    return Padding(
      padding: const EdgeInsets.only(bottom: Insets.sm),
      child: Semantics(
        selected: selected,
        button: true,
        label: '$name, ${mentor.online ? 'Online' : 'Offline'}',
        child: Material(
          color: selected ? AppColors.infoBg : AppColors.card,
          borderRadius: BorderRadius.circular(Radii.md),
          child: InkWell(
            borderRadius: BorderRadius.circular(Radii.md),
            onTap: onTap,
            child: Container(
              padding: const EdgeInsets.all(Insets.md),
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(Radii.md),
                border: Border.all(
                  color: selected
                      ? AppColors.loginAccent
                      : AppColors.borderHairline,
                  width: selected ? 1.5 : 1,
                ),
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Icon(
                    selected ? LucideIcons.circleDot : LucideIcons.circle,
                    size: 18,
                    color: selected
                        ? AppColors.loginAccent
                        : AppColors.textTertiary,
                  ),
                  const Gap(Insets.sm),
                  CircleAvatar(
                    radius: 16,
                    backgroundColor: AppColors.primaryWash,
                    backgroundImage: mentor.avatarUrl != null
                        ? NetworkImage(mentor.avatarUrl!)
                        : null,
                    child: mentor.avatarUrl == null
                        ? const Icon(
                            LucideIcons.graduationCap,
                            size: 16,
                            color: AppColors.textPrimary,
                          )
                        : null,
                  ),
                  const Gap(Insets.sm),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          name,
                          style: textTheme.titleSmall?.copyWith(
                            fontWeight: FontWeight.w700,
                            color: AppColors.textPrimary,
                          ),
                        ),
                        const Gap(2),
                        Row(
                          children: [
                            Container(
                              width: 7,
                              height: 7,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                color: mentor.online
                                    ? AppColors.success
                                    : AppColors.textTertiary,
                              ),
                            ),
                            const Gap(Insets.xs),
                            Text(
                              mentor.online ? 'Online' : 'Offline',
                              style: textTheme.bodySmall?.copyWith(
                                color: mentor.online
                                    ? AppColors.success
                                    : AppColors.textTertiary,
                              ),
                            ),
                          ],
                        ),
                        const Gap(2),
                        Text(
                          mentor.matchReason?.trim().isNotEmpty == true
                              ? mentor.matchReason!.trim()
                              : 'Sẵn sàng hỗ trợ câu hỏi của môn học này.',
                          style: textTheme.bodySmall?.copyWith(
                            color: AppColors.textSecondary,
                          ),
                        ),
                        if (details.isNotEmpty) ...[
                          const Gap(2),
                          Text(
                            details,
                            style: textTheme.labelSmall?.copyWith(
                              color: AppColors.textTertiary,
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _EmptyMentors extends StatelessWidget {
  const _EmptyMentors({
    required this.message,
    required this.actionLabel,
    required this.onAction,
  });

  final String message;
  final String actionLabel;
  final VoidCallback onAction;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          message,
          style: Theme.of(
            context,
          ).textTheme.bodySmall?.copyWith(color: AppColors.textSecondary),
        ),
        const Gap(Insets.sm),
        FptButton(
          label: actionLabel,
          icon: LucideIcons.search,
          size: FptButtonSize.sm,
          variant: FptButtonVariant.secondary,
          onPressed: onAction,
        ),
      ],
    );
  }
}
