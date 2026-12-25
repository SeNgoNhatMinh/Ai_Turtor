import { afterEach, describe, expect, it, vi } from 'vitest';
import { normalizeAdminStats } from '../../src/features/admin/dashboard/useAdminDashboardController';

vi.mock('../../src/services/apiClient', async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    request: vi.fn(async () => ({})),
    uploadRequest: vi.fn(async () => ({})),
    blobRequest: vi.fn(async () => new Blob()),
  };
});

const { request, uploadRequest } = await import('../../src/services/apiClient');
const { API_BASE_URL } = await import('../../src/services/apiClient');
const { adminUsersApi } = await import('../../src/services/adminUsersApi');
const { adminAcademicApi } = await import('../../src/services/adminAcademicApi');

const lastCall = (mock) => {
  const [url, options = {}] = mock.mock.calls.at(-1);
  return { url: String(url).replace(API_BASE_URL, ''), method: options.method || 'GET' };
};

afterEach(() => vi.clearAllMocks());

describe('admin API paths', () => {
  it('lists accounts with q, role, active=false and page=0 kept', async () => {
    await adminUsersApi.getAdminUsers('an', 'TEACHER', false, { page: 0, size: 20 });
    expect(lastCall(request)).toEqual({ url: '/admin/users?q=an&role=TEACHER&active=false&page=0&size=20', method: 'GET' });
  });

  it('keeps teacher accounts and mentor profiles on different endpoints', async () => {
    await adminUsersApi.updateTeacherRole('t/1', 'SENIOR_MENTOR');
    expect(lastCall(request)).toEqual({ url: '/admin/teachers/t%2F1/role', method: 'PATCH' });
    await adminUsersApi.deleteAdminMentor('m 1');
    expect(lastCall(request)).toEqual({ url: '/admin/mentors/m%201', method: 'DELETE' });
    await adminUsersApi.deleteAdminUser('u-1');
    expect(lastCall(request)).toEqual({ url: '/admin/users/u-1', method: 'DELETE' });
  });

  it('filters enrollments with "query", not the "q" of the account list', async () => {
    await adminAcademicApi.getEnrollments({ courseId: 'TST101', classId: 'A1', status: 'ACTIVE', query: 'an' });
    expect(lastCall(request).url).toBe('/admin/enrollments?courseId=TST101&classId=A1&status=ACTIVE&query=an');
  });

  it('deletes an enrollment by its own ID, and a class member by the full triple', async () => {
    await adminAcademicApi.deleteEnrollment('enr-1');
    expect(lastCall(request)).toEqual({ url: '/admin/enrollments/enr-1', method: 'DELETE' });
    expect(request).toHaveBeenCalledTimes(1);
    await adminAcademicApi.removeStudentFromClass('TST101', 'A1', 'stu-1');
    // The admin page uses the admin path (the /courses alias is admin-only too).
    expect(lastCall(request)).toEqual({ url: '/admin/class-sections/TST101/A1/students/stu-1', method: 'DELETE' });
    expect(request).toHaveBeenCalledTimes(2);
  });

  it('puts the course before the class in the student import path and sends dryRun', async () => {
    const form = new FormData();
    await adminAcademicApi.importClassStudents('TST101', 'A1', form, { dryRun: true });
    expect(String(uploadRequest.mock.calls.at(-1)[0]).replace(API_BASE_URL, ''))
      .toBe('/admin/class-sections/TST101/A1/students/import?dryRun=true');
  });

  it('only sends cascade=true when asked', async () => {
    await adminAcademicApi.deleteCourse('TST101');
    expect(lastCall(request)).toEqual({ url: '/admin/courses/TST101', method: 'DELETE' });
    await adminAcademicApi.deleteCourse('TST101', { cascade: true });
    expect(lastCall(request)).toEqual({ url: '/admin/courses/TST101?cascade=true', method: 'DELETE' });
  });

  it('never builds /api/api or literal undefined/null segments', async () => {
    await adminAcademicApi.getClassSections('TST101');
    const { url } = lastCall(request);
    expect(url).toBe('/academic/courses/TST101/class-sections');
    for (const [called] of request.mock.calls) {
      expect(String(called)).not.toMatch(/\/api\/api\/|undefined|null/);
    }
  });
});

describe('dashboard course count', () => {
  it('uses the server count, including 0, without loading the course list', async () => {
    const loadCourses = vi.fn();
    await expect(normalizeAdminStats({ users: 3, courses: 0 }, loadCourses)).resolves.toMatchObject({ courses: 0 });
    await expect(normalizeAdminStats({ academic: { courses: '4' } }, loadCourses)).resolves.toMatchObject({ courses: 4 });
    expect(loadCourses).not.toHaveBeenCalled();
  });

  it('counts the course list only when an older server sends no count', async () => {
    const loadCourses = vi.fn(async () => [{ courseId: 'A' }, { courseId: 'B' }]);
    await expect(normalizeAdminStats({ users: 1 }, loadCourses)).resolves.toMatchObject({ courses: 2 });
    await expect(normalizeAdminStats(null, async () => null)).resolves.toMatchObject({ courses: 0 });
  });
});

describe('student import messages', async () => {
  const { describeImportOutcome } = await import('../../src/features/admin/academic/importOutcome');

  it('never says rows were saved when the server reports errors with HTTP 200', () => {
    const failed = describeImportOutcome({ success: false, errorCount: 2, successCount: 5 }, false);
    expect(failed).toMatchObject({ type: 'error', saved: false });
    expect(failed.message).toContain('chưa lưu');
  });

  it('keeps a dry run unsaved and a clean import saved', () => {
    expect(describeImportOutcome({ success: true, successCount: 3 }, true)).toMatchObject({ saved: false, type: 'success' });
    expect(describeImportOutcome({ success: true, successCount: 3 }, false)).toMatchObject({ saved: true });
  });
});
