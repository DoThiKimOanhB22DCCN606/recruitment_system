const vietnamTimeZone = 'Asia/Ho_Chi_Minh';
const dateFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: vietnamTimeZone, day: '2-digit', month: '2-digit', year: 'numeric',
});
const timeFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: vietnamTimeZone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});
const timeWithSecondsFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: vietnamTimeZone, hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
});

export const datePlaceholder = 'dd/mm/yyyy';
export const dateTimePlaceholder = 'dd/mm/yyyy hh:mm';
export const dateFormatError = 'Nhập ngày hợp lệ theo định dạng dd/mm/yyyy.';
export const dateTimeFormatError = 'Nhập ngày giờ hợp lệ theo định dạng dd/mm/yyyy hh:mm.';

export function formatDateInput(value) {
  const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value ?? '');
  return parts ? `${parts[3]}/${parts[2]}/${parts[1]}` : '';
}

export function parseDateInput(value) {
  const parts = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(value?.trim() ?? '');
  if (!parts || parts[3] === '0000') return null;
  const iso = `${parts[3]}-${parts[2]}-${parts[1]}`;
  const date = new Date(`${iso}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === iso ? iso : null;
}

export function formatDateTimeInput(value) {
  const parts = /^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2})/.exec(value ?? '');
  return parts ? `${formatDateInput(parts[1])} ${parts[2]}` : '';
}

export function parseDateTimeInput(value) {
  const parts = /^(\S+)\s+((?:[01]\d|2[0-3]):[0-5]\d)$/.exec(value?.trim() ?? '');
  const date = parts && parseDateInput(parts[1]);
  return date ? `${date}T${parts[2]}` : null;
}

export function vietnamDateTime(value) {
  if (!value) return new Date(NaN);
  const local = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?$/.test(value);
  return new Date(local ? `${value}+07:00` : value);
}

export function formatDate(value) {
  const dateOnly = formatDateInput(value);
  if (dateOnly) return dateOnly;
  const date = vietnamDateTime(value);
  return Number.isNaN(date.getTime()) ? '—' : dateFormatter.format(date);
}

export function formatDateTime(value, withSeconds = false) {
  const date = vietnamDateTime(value);
  if (Number.isNaN(date.getTime())) return '—';
  const formatter = withSeconds ? timeWithSecondsFormatter : timeFormatter;
  return `${dateFormatter.format(date)} ${formatter.format(date)}`;
}
