/**
 * The message for an import result. The server answers 200 even when rows have errors
 * (success=false); in that case nothing was saved, so the message must not say it was.
 */
export function describeImportOutcome(result, dryRun) {
  const errorCount = Number(result?.errorCount || 0);
  const successCount = Number(result?.successCount || 0);
  const failed = result?.success === false || errorCount > 0;
  if (failed) {
    const rows = errorCount > 0 ? `${errorCount} dòng lỗi` : 'lỗi';
    return {
      type: 'error',
      saved: false,
      message: dryRun
        ? `Tệp có ${rows}. Hãy sửa rồi kiểm tra lại.`
        : `Tệp có ${rows} nên chưa lưu sinh viên nào.`,
    };
  }
  if (dryRun) {
    return { type: 'success', saved: false, message: `Dữ liệu hợp lệ: ${successCount} dòng. Chưa lưu.` };
  }
  return { type: 'success', saved: true, message: `Đã import ${successCount} sinh viên.` };
}
