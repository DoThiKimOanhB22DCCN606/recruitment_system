export const CV_FILE_ACCEPT = '.pdf,application/pdf';
export const CV_FILE_HINT = 'Chỉ nhận tệp PDF, tối đa 5 MB.';

const sizeError = 'Tệp CV vượt quá 5 MB. Vui lòng chọn tệp khác.';
const formatError = 'Tệp PDF không hợp lệ. Vui lòng chọn tệp PDF khác.';

export function validateCvFile(file) {
  if (file.size === 0) return 'Tệp CV trống. Vui lòng chọn tệp khác.';
  if (file.size > 5 * 1024 * 1024) return sizeError;
  if (!/\.pdf$/i.test(file.name)) return 'Chỉ hỗ trợ CV định dạng PDF (.pdf).';
  return null;
}

export function getCvUploadError(error) {
  const message = error?.message || '';
  if (error?.status === 413 || /upload size exceeded|file size exceeds|vượt quá 5 MB/i.test(message)) {
    return sizeError;
  }
  if (/invalid file format|could not read uploaded file content|PDF không hợp lệ/i.test(message)) {
    return formatError;
  }
  if (/maximum limit of 3 CVs/i.test(message)) {
    return 'Bạn đã tải lên tối đa 3 CV. Vui lòng xóa một CV trước khi tải lên tệp mới.';
  }
  return 'Không thể tải CV lên. Vui lòng thử lại.';
}
