import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/network_providers.dart';
import '../../../shared/models/student_dashboard.dart';
import '../../../shared/models/student_overview_stats.dart';

class HomeRepository {
  HomeRepository(this._dio);

  final Dio _dio;

  Future<StudentDashboard> fetchDashboard({
    required String studentId,
    required String requesterId,
    required String requesterRole,
  }) async {
    final response = await _dio.get<Map<String, dynamic>>(
      '/api/students/$studentId/dashboard',
      queryParameters: {
        'requesterId': requesterId,
        'requesterRole': requesterRole,
      },
    );
    return StudentDashboard.fromJson(response.data ?? {});
  }

  /// Cùng API với trang Tổng quan trên web.
  Future<StudentOverviewStats> fetchOverviewStats({
    required String studentId,
    required String requesterId,
    required String requesterRole,
  }) async {
    final response = await _dio.get<Map<String, dynamic>>(
      '/api/students/$studentId/overview-stats',
      queryParameters: {
        'requesterId': requesterId,
        'requesterRole': requesterRole,
      },
    );
    return StudentOverviewStats.fromJson(response.data ?? {});
  }
}

final homeRepositoryProvider = Provider<HomeRepository>((ref) {
  return HomeRepository(ref.watch(springDioProvider));
});
