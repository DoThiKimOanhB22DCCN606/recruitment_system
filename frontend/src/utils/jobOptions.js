export const EMPLOYMENT_TYPES = [
  { value: 'FULL_TIME', label: 'Toàn thời gian' },
  { value: 'PART_TIME', label: 'Bán thời gian' },
  { value: 'CONTRACT', label: 'Theo hợp đồng' },
  { value: 'INTERNSHIP', label: 'Thực tập' },
];

export const EXPERIENCE_LEVELS = [
  { value: 'INTERN', label: 'Thực tập sinh' },
  { value: 'JUNIOR', label: 'Junior' },
  { value: 'MID', label: 'Middle' },
  { value: 'SENIOR', label: 'Senior' },
  { value: 'LEAD', label: 'Trưởng nhóm' },
];

export const WORK_TYPES = [
  { value: 'ONSITE', label: 'Tại văn phòng' },
  { value: 'HYBRID', label: 'Linh hoạt' },
  { value: 'REMOTE', label: 'Từ xa' },
];

export function getJobOptionLabel(options, value) {
  return options.find((option) => option.value === value)?.label ?? value;
}
