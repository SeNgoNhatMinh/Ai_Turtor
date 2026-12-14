import 'package:intl/intl.dart';

final vnDateFormat = DateFormat('dd/MM/yyyy', 'vi');
final vnDateTimeFormat = DateFormat('dd/MM/yyyy HH:mm', 'vi');
final vnDayFormat = DateFormat('EEEE, dd/MM/yyyy', 'vi');

String formatFileSize(int bytes) {
  if (bytes < 1024) return '$bytes B';
  if (bytes < 1024 * 1024) return '${(bytes / 1024).toStringAsFixed(1)} KB';
  return '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';
}

String formatRelativeTime(DateTime dateTime) {
  final diff = DateTime.now().difference(dateTime);
  if (diff.inMinutes < 1) return 'Vừa xong';
  if (diff.inHours < 1) return '${diff.inMinutes} phút trước';
  if (diff.inDays < 1) return '${diff.inHours} giờ trước';
  if (diff.inDays < 7) return '${diff.inDays} ngày trước';
  return vnDateFormat.format(dateTime);
}

int riskPercentForLevel(String level) {
  return switch (level.toUpperCase()) {
    'HIGH' => 85,
    'MEDIUM' => 60,
    'LOW' => 30,
    _ => 45,
  };
}
