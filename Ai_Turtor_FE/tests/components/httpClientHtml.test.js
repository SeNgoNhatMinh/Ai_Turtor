import { afterEach, describe, expect, it, vi } from 'vitest';
import { httpRequest } from '../../src/services/httpClient';

function respond(status, contentType, body) {
  return vi.fn(async () => new Response(body, { status, headers: { 'content-type': contentType } }));
}

afterEach(() => vi.unstubAllGlobals());

describe('API responses', () => {
  it('rejects the app page served with HTTP 200 instead of API data', async () => {
    vi.stubGlobal('fetch', respond(200, 'text/html; charset=utf-8', '<!doctype html><div id="root"></div>'));
    await expect(httpRequest('/admin/users', { retries: 0 }))
      .rejects.toMatchObject({ code: 'UNEXPECTED_HTML_RESPONSE', status: 200 });
  });

  it('rejects an HTML page where a file download was expected', async () => {
    vi.stubGlobal('fetch', respond(200, 'text/html', '<html></html>'));
    await expect(httpRequest('/admin/class-sections/students/import/template.xlsx', { responseType: 'blob', retries: 0 }))
      .rejects.toMatchObject({ code: 'UNEXPECTED_HTML_RESPONSE' });
  });

  it('returns JSON data and files as before', async () => {
    vi.stubGlobal('fetch', respond(200, 'application/json', '{"users":[]}'));
    await expect(httpRequest('/admin/users')).resolves.toEqual({ users: [] });
    vi.stubGlobal('fetch', respond(200, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', 'xlsx'));
    const file = await httpRequest('/x.xlsx', { responseType: 'blob' });
    expect(file.size).toBe(4);
    expect(file.type).toBe('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
  });

  it('keeps 403, 404 and 405 as their own errors', async () => {
    for (const status of [403, 404, 405]) {
      vi.stubGlobal('fetch', respond(status, 'application/json', '{"error":"x"}'));
      await expect(httpRequest('/admin/users', { retries: 0 })).rejects.toMatchObject({ status });
    }
  });
});
