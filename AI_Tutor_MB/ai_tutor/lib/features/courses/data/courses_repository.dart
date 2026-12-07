import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/network_providers.dart';
import '../../../core/utils/json_helpers.dart';
import '../../../shared/models/course.dart';
import '../../../shared/models/course_material.dart';

class CoursesRepository {
  CoursesRepository(this._dio);

  final Dio _dio;

  Future<List<Course>> fetchStudentCourses(String studentId) async {
    final response = await _dio.get<dynamic>(
      '/api/students/$studentId/courses',
    );
    return parseList(response.data, Course.fromJson);
  }

  /// Danh mục môn (`GET /api/courses`) — nguồn tên môn đầy đủ, vì enrollment
  /// thường không lưu `courseName`.
  Future<List<Course>> fetchCourseCatalog() async {
    final response = await _dio.get<dynamic>('/api/courses');
    return parseList(response.data, Course.fromJson);
  }

  Future<List<CourseMaterial>> fetchMaterials(
    String courseId, {
    String? classId,
  }) async {
    final response = await _dio.get<dynamic>(
      '/api/courses/$courseId/materials',
      queryParameters: {
        if (classId != null && classId.isNotEmpty) 'classId': classId,
      },
    );
    final data = response.data;
    final list = data is Map ? data['materials'] : data;
    return parseList(list, CourseMaterial.fromJson);
  }

  Future<void> downloadMaterialPdf({
    required String courseId,
    required String materialId,
    required String savePath,
  }) async {
    await _dio.download(
      '/api/courses/$courseId/materials/$materialId/pdf',
      savePath,
      options: Options(receiveTimeout: const Duration(minutes: 5)),
    );
  }

  String materialPdfApiPath(String courseId, String materialId) =>
      '/api/courses/$courseId/materials/$materialId/pdf';

  String studentClassMaterialPdfApiPath({
    required String studentId,
    required String courseId,
    required String classId,
    required String materialId,
  }) =>
      '/api/students/$studentId/courses/$courseId/classes/$classId/materials/$materialId/pdf';

  String materialPdfUrl(String courseId, String materialId) {
    final base = _dio.options.baseUrl.replaceAll(RegExp(r'/$'), '');
    return '$base/api/courses/$courseId/materials/$materialId/pdf';
  }

  String materialPageImageUrl(
    String courseId,
    String materialId,
    int pageNumber,
  ) {
    final base = _dio.options.baseUrl.replaceAll(RegExp(r'/$'), '');
    return '$base/api/courses/$courseId/materials/$materialId/pages/$pageNumber/image';
  }
}

final coursesRepositoryProvider = Provider<CoursesRepository>((ref) {
  return CoursesRepository(ref.watch(springDioProvider));
});
