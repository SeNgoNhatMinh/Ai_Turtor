import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  announcementsApi, assignClassTeacher, auditLogsApi, deletedAccountsApi, semestersApi, studentAccountImportApi, teachingLoadApi,
} from '../../src/services/adminManagementApi';
import { blobRequest, request, uploadRequest } from '../../src/services/apiClient';
import { fold, formatDate, matches } from '../../src/features/admin/management/managementFormat';
import { downloadCsv } from '../../src/features/learning-statistics/statisticsFormat';

vi.mock('../../src/services/apiClient', () => ({
  API_BASE_URL: '/api',
  request: vi.fn(),
  blobRequest: vi.fn(),
  uploadRequest: vi.fn(),
  getUserFacingError: (error, fallback) => error?.message || fallback,
}));

beforeEach(() => {
  vi.clearAllMocks();
  request.mockResolvedValue({});
});

describe('adminManagementApi', () => {
  it('reads and writes terms under /api/admin/semesters', async () => {
    request.mockResolvedValueOnce({ semesters: [{ code: 'FA26' }] });
    expect(await semestersApi.list()).toEqual([{ code: 'FA26' }]);
    await semestersApi.update('FA 26', { name: 'x' });
    expect(request).toHaveBeenLastCalledWith('/api/admin/semesters/FA%2026', expect.objectContaining({ method: 'PUT', body: '{"name":"x"}' }));
    await semestersApi.assignClasses('FA26', [{ courseId: 'PRJ301', classId: 'SE1801' }], []);
    expect(request).toHaveBeenLastCalledWith('/api/admin/semesters/FA26/classes', expect.objectContaining({
      method: 'PUT', body: JSON.stringify({ add: [{ courseId: 'PRJ301', classId: 'SE1801' }], remove: [] }),
    }));
  });

  it('leaves empty filters out of the query string', async () => {
    await auditLogsApi.search({ from: '2026-12-01', to: '', actorId: null, q: 'Lê Bình', page: 0, size: 50 });
    expect(request).toHaveBeenLastCalledWith('/api/admin/audit-logs?from=2026-12-01&q=L%C3%AA+B%C3%ACnh&page=0&size=50', expect.anything());
    request.mockResolvedValueOnce({ accounts: [{ userId: 'u1' }] });
    expect(await deletedAccountsApi.list({ role: '' })).toEqual([{ userId: 'u1' }]);
    expect(request).toHaveBeenLastCalledWith('/api/admin/deleted-accounts', expect.anything());
    await teachingLoadApi.get({ semester: 'NONE', includeClosed: false });
    expect(request).toHaveBeenLastCalledWith('/api/admin/teaching-load?semester=NONE&includeClosed=false', expect.anything());
  });

  it('reads the signed-in user\'s announcements without sending them to the login page', async () => {
    request.mockResolvedValueOnce({ announcements: [{ id: 'a1' }] });
    expect(await announcementsApi.mine()).toEqual([{ id: 'a1' }]);
    expect(request).toHaveBeenLastCalledWith('/api/announcements/me', expect.objectContaining({ skipUnauthorizedRedirect: true }));
  });

  it('sends the Excel file as the "file" form field', async () => {
    const file = new File(['x'], 'ds.xlsx');
    await studentAccountImportApi.preview(file);
    const [url, form] = uploadRequest.mock.calls[0];
    expect(url).toBe('/api/admin/student-accounts/import/preview');
    expect(form.get('file').name).toBe('ds.xlsx');
    await studentAccountImportApi.template();
    expect(blobRequest).toHaveBeenCalledWith('/api/admin/student-accounts/import/template.xlsx');
  });

  it('changes only the teacher when it gives a class a teacher', async () => {
    request.mockResolvedValueOnce({
      courseId: 'MAE101', classId: 'SE1802', semesterId: 'FA26', status: 'ACTIVE', teacherId: 'old', teacherName: 'Cũ',
    });
    await assignClassTeacher('MAE101', 'SE1802', { teacherId: 't2', name: 'Phạm Hòa', email: 'hoa@x.vn' });
    expect(request).toHaveBeenNthCalledWith(1, '/api/admin/courses/MAE101/class-sections/SE1802');
    const [url, options] = request.mock.calls[1];
    expect(url).toBe('/api/admin/courses/MAE101/class-sections/SE1802');
    expect(JSON.parse(options.body)).toEqual({
      courseId: 'MAE101', classId: 'SE1802', semesterId: 'FA26', status: 'ACTIVE', teacherId: 't2', teacherName: 'Phạm Hòa', teacherEmail: 'hoa@x.vn',
    });
  });
});

describe('managementFormat', () => {
  it('searches without accents or case and formats dates', () => {
    expect(fold(' Đặng Thị Hòa ')).toBe('dang thi hoa');
    expect(matches('thoi hoc', 'Thôi học')).toBe(true);
    expect(matches('xyz', 'Thôi học', null)).toBe(false);
    expect(formatDate('2026-09-01T08:00:00')).toBe('01/09/2026');
    expect(formatDate(null)).toBe('-');
  });
});

describe('downloadCsv', () => {
  it('keeps typed text from running as a spreadsheet formula but leaves numbers alone', async () => {
    let blob;
    const created = vi.spyOn(URL, 'createObjectURL').mockImplementation((value) => {
      blob = value;
      return 'blob:x';
    });
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});
    downloadCsv('x.csv', [
      { title: 'Tên', value: (row) => row.name },
      { title: 'Số', value: (row) => row.value },
    ], [{ name: '=HYPERLINK("http://x")', value: -5 }, { name: '-3,5', value: '+1' }]);
    const text = await blob.text();
    expect(created).toHaveBeenCalled();
    expect(text).toContain('"\'=HYPERLINK(""http://x"")",-5');
    expect(text).toContain('"-3,5",\'+1');
  });
});
