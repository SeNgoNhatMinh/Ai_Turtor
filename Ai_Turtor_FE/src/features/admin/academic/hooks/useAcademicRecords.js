import { useCallback, useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../../app/queryKeys';
import { adminAcademicApi } from '../../../../services/adminAcademicApi';
import { getUserFacingError } from '../../../../services/apiClient';
import { confirmDanger } from '../../../../components/common/confirmDialog';
import {
  useRealtimeEvent,
  useRealtimeReconnect,
} from '../../../realtime/realtimeContext';
import { REALTIME_EVENT_TYPES } from '../../../realtime/realtimeEvents';
import {
  getClassCode,
  getCourseCode,
  getEnrollmentId,
} from '../adminAcademicUtils';

const EMPTY_LIST = [];

export function useAcademicRecords({
  triggerToast,
  formCourse,
  formClass,
  formEnroll,
}) {
  const queryClient = useQueryClient();
  const [selectedCourseId, setSelectedCourseId] = useState('');

  const coursesQuery = useQuery({
    queryKey: queryKeys.adminCourses(),
    queryFn: ({ signal }) => adminAcademicApi.getCourses({ signal }),
    staleTime: 60_000,
  });
  const classSectionsQuery = useQuery({
    queryKey: queryKeys.adminClassSections(selectedCourseId),
    queryFn: ({ signal }) => adminAcademicApi.getClassSections(selectedCourseId, { signal }),
    enabled: Boolean(selectedCourseId),
    staleTime: 30_000,
  });
  useEffect(() => {
    const error = coursesQuery.error || classSectionsQuery.error;
    if (!error) return;
    triggerToast(getUserFacingError(error, 'Không thể tải đầy đủ dữ liệu học vụ.'), 'error');
  }, [classSectionsQuery.error, coursesQuery.error, triggerToast]);

  const loadCourses = useCallback(() => queryClient.invalidateQueries({
    queryKey: queryKeys.adminCourses(),
    exact: true,
  }), [queryClient]);

  const loadClassSections = useCallback(async (courseId = selectedCourseId) => {
    const normalizedCourseId = String(courseId || '').trim();
    if (!normalizedCourseId) return;
    if (normalizedCourseId !== selectedCourseId) setSelectedCourseId(normalizedCourseId);
    await queryClient.invalidateQueries({
      queryKey: queryKeys.adminClassSections(normalizedCourseId),
      exact: true,
    });
  }, [queryClient, selectedCourseId]);

  const handleCourseSelect = useCallback((courseId) => {
    setSelectedCourseId(courseId || '');
  }, []);

  // Refreshes every admin enrollment list (by student, class and course).
  const loadStudentEnrollments = useCallback(() => queryClient.invalidateQueries({
    queryKey: ['admin', 'academic', 'enrollments'],
  }), [queryClient]);

  const handleCreateCourse = async (values) => {
    try {
      await adminAcademicApi.createCourse({
        courseId: values.courseId,
        courseName: values.courseName,
        description: values.description,
        credits: values.credits,
        status: 'ACTIVE',
      });
      triggerToast('Đã tạo môn học mới.');
      formCourse.resetFields();
      await loadCourses();
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể tạo môn học.'), 'error');
    }
  };

  const handleCreateClass = async (values) => {
    try {
      await adminAcademicApi.createClassSection({
        courseId: values.courseId,
        classId: values.classCode,
        teacherId: values.teacherId,
        teacherName: values.teacherName,
        teacherEmail: values.teacherEmail,
        semesterId: values.semesterId || null,
        status: 'ACTIVE',
      });
      triggerToast('Đã tạo lớp học phần mới.');
      formClass.resetFields();
      if (selectedCourseId) await loadClassSections(selectedCourseId);
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể tạo lớp học phần.'), 'error');
    }
  };

  const handleCreateEnrollment = async (values) => {
    try {
      await adminAcademicApi.createEnrollment({
        studentId: values.studentId,
        courseId: values.courseId,
        classId: values.classId,
        status: 'ACTIVE',
      });
      triggerToast('Đã ghi danh sinh viên vào lớp.');
      formEnroll.resetFields();
      await loadStudentEnrollments();
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể ghi danh sinh viên.'), 'error');
    }
  };

  const handleDeleteCourse = (record) => {
    const courseId = getCourseCode(record);
    if (!courseId) return triggerToast('Môn học này thiếu mã định danh.', 'error');
    confirmDanger({
      title: `Xóa toàn bộ môn ${courseId}?`,
      content: 'Tất cả lớp học phần, ghi danh, học liệu, bài tập, quiz và lịch sử học thuộc môn này sẽ bị xóa vĩnh viễn.',
      okText: 'Xóa toàn bộ',
      onOk: async () => {
        try {
          await adminAcademicApi.deleteCourse(courseId, { cascade: true });
          triggerToast('Đã xóa môn học và toàn bộ dữ liệu liên quan.');
          await loadCourses();
          queryClient.removeQueries({ queryKey: queryKeys.adminClassSections(courseId), exact: true });
          if (selectedCourseId === courseId) setSelectedCourseId('');
        } catch (error) {
          triggerToast(getUserFacingError(error, 'Không thể xóa môn học.'), 'error');
        }
      },
    });
  };

  const handleDeleteClassSection = (record) => {
    const courseId = record.courseId || selectedCourseId;
    const classId = getClassCode(record);
    if (!courseId || !classId) return triggerToast('Lớp học phần thiếu mã môn hoặc mã lớp.', 'error');
    confirmDanger({
      title: 'Xóa lớp học phần?',
      content: `Lớp ${classId} của môn ${courseId} sẽ bị xóa.`,
      onOk: async () => {
        try {
          await adminAcademicApi.deleteClassSection(courseId, classId);
          triggerToast('Đã xóa lớp học phần.');
          await loadClassSections(courseId);
        } catch (error) {
          triggerToast(getUserFacingError(error, 'Không thể xóa lớp học phần.'), 'error');
        }
      },
    });
  };

  const invalidateAll = useCallback(() => {
    loadCourses();
    if (selectedCourseId) loadClassSections(selectedCourseId);
    loadStudentEnrollments();
  }, [loadClassSections, loadCourses, loadStudentEnrollments, selectedCourseId]);

  // Every academic screen keeps its own class-section query per course (the
  // enrollment form and lookup included), so refresh the changed course's
  // sections wherever they are shown, not only the course picked here.
  const refreshClassSectionsFor = useCallback((courseId) => queryClient.invalidateQueries({
    queryKey: courseId
      ? queryKeys.adminClassSections(courseId)
      : ['admin', 'academic', 'class-sections'],
  }), [queryClient]);

  useRealtimeEvent(REALTIME_EVENT_TYPES.academicEntity, (event) => {
    const type = event.type || '';
    if (type.startsWith('COURSE_')) loadCourses();
    else if (type.startsWith('CLASS_SECTION_')) refreshClassSectionsFor(event.data?.courseId);
    else if (type.startsWith('ENROLLMENT_')) loadStudentEnrollments();
  });

  useRealtimeReconnect(invalidateAll);

  const handleDeleteEnrollment = (record) => {
    const enrollmentId = getEnrollmentId(record);
    const courseId = record.courseId;
    const classId = record.classId;
    const studentId = record.studentId || record.userId;
    if (!enrollmentId && (!courseId || !classId || !studentId)) {
      return triggerToast('Bản ghi thiếu mã cần thiết để xóa ghi danh.', 'error');
    }
    confirmDanger({
      title: 'Xóa ghi danh?',
      content: 'Sinh viên sẽ bị xóa khỏi lớp học phần đã chọn.',
      okText: 'Xóa khỏi lớp',
      onOk: async () => {
        try {
          if (enrollmentId) {
            await adminAcademicApi.deleteEnrollment(enrollmentId);
          } else {
            await adminAcademicApi.removeStudentFromClass(courseId, classId, studentId);
          }
          triggerToast('Đã xóa sinh viên khỏi lớp.');
          await loadStudentEnrollments();
        } catch (error) {
          triggerToast(getUserFacingError(error, 'Không thể xóa ghi danh.'), 'error');
        }
      },
    });
  };

  return {
    courses: coursesQuery.data || EMPTY_LIST,
    classSections: selectedCourseId ? classSectionsQuery.data || EMPTY_LIST : EMPTY_LIST,
    selectedCourseId,
    academicLoading: Boolean(selectedCourseId)
      && (classSectionsQuery.isPending || classSectionsQuery.isFetching),
    referenceDataLoading: coursesQuery.isPending,
    loadCourses,
    loadClassSections,
    loadStudentEnrollments,
    handleCourseSelect,
    handleCreateCourse,
    handleCreateClass,
    handleCreateEnrollment,
    handleDeleteCourse,
    handleDeleteClassSection,
    handleDeleteEnrollment,
  };
}
