import { formatDate, vietnamDateTime } from './dates';

const DAY_MS = 24 * 60 * 60 * 1000;
const usd = new Intl.NumberFormat('en-US', { maximumFractionDigits: 0 });
const millions = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 1 });

const toNumber = (value) => {
  if (value === null || value === undefined || value === '') return null;
  const number = Number(value);
  return Number.isFinite(number) && number > 0 ? number : null;
};

/** VND amounts read as "15 triệu" / "1,5 tỷ", the way Vietnamese job boards show them. */
function vndShort(amount) {
  if (amount >= 1_000_000_000) return `${millions.format(amount / 1_000_000_000)} tỷ`;
  if (amount >= 1_000_000) return `${millions.format(amount / 1_000_000)} triệu`;
  return `${millions.format(amount / 1_000)} nghìn`;
}

/** "15 - 22 triệu", "Từ 15 triệu", "Tới 50 triệu", "Thoả thuận"; USD as "$1,500 - 2,500". */
export function formatSalaryRange(min, max, currency = 'VND') {
  const low = toNumber(min);
  const high = toNumber(max);
  if (low == null && high == null) return 'Thoả thuận';
  if ((currency || 'VND').toUpperCase() === 'USD') {
    if (low != null && high != null) return `$${usd.format(low)} - ${usd.format(high)}`;
    return low != null ? `Từ $${usd.format(low)}` : `Tới $${usd.format(high)}`;
  }
  if (low != null && high != null) {
    // Share the unit when both ends are in millions: "15 - 22 triệu".
    if (low >= 1_000_000 && high < 1_000_000_000) {
      return `${millions.format(low / 1_000_000)} - ${millions.format(high / 1_000_000)} triệu`;
    }
    return `${vndShort(low)} - ${vndShort(high)}`;
  }
  return low != null ? `Từ ${vndShort(low)}` : `Tới ${vndShort(high)}`;
}

/** A single amount such as an offer salary: "22 triệu" or "$2,000". */
export function formatSalary(amount, currency = 'VND') {
  const value = toNumber(amount);
  if (value == null) return 'Thoả thuận';
  return (currency || 'VND').toUpperCase() === 'USD' ? `$${usd.format(value)}` : vndShort(value);
}

const startOfDay = (date) => {
  const copy = new Date(date);
  copy.setHours(0, 0, 0, 0);
  return copy;
};

/** Whole calendar days from today to the date (negative in the past); null when the date is missing. */
export function daysFromToday(value) {
  if (!value) return null;
  const date = vietnamDateTime(value);
  if (Number.isNaN(date.getTime())) return null;
  return Math.round((startOfDay(date) - startOfDay(new Date())) / DAY_MS);
}

/** "Hôm nay", "Hôm qua", "3 ngày trước", "2 tuần trước", "4 tháng trước". */
export function formatRelative(value) {
  const days = daysFromToday(value);
  if (days == null) return '';
  const ago = -days;
  if (ago <= 0) return 'Hôm nay';
  if (ago === 1) return 'Hôm qua';
  if (ago < 7) return `${ago} ngày trước`;
  if (ago < 30) return `${Math.floor(ago / 7)} tuần trước`;
  if (ago < 365) return `${Math.floor(ago / 30)} tháng trước`;
  return `${Math.floor(ago / 365)} năm trước`;
}

/** Deadline wording for postings and offers: "Còn 12 ngày", "Hết hạn hôm nay", "Đã hết hạn". */
export function deadlineText(value) {
  const days = daysFromToday(value);
  if (days == null) return '';
  if (days < 0) return 'Đã hết hạn';
  if (days === 0) return 'Hết hạn hôm nay';
  return `Còn ${days} ngày`;
}

/** Posted within the last three days. */
export const isNewPosting = (publishedAt) => {
  const days = daysFromToday(publishedAt);
  return days != null && days >= -3;
};

/** Deadline within the next five days (and not passed). */
export const isClosingSoon = (expiresAt) => {
  const days = daysFromToday(expiresAt);
  return days != null && days >= 0 && days <= 5;
};

export { formatDate };
