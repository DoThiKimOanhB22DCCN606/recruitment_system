const stageLabels = new Map([
  ['new', 'Đã nộp hồ sơ'],
  ['sourced', 'Đã nộp hồ sơ'],
  ['screening', 'Đang xem xét hồ sơ'],
  ['interviewing', 'Phỏng vấn'],
  ['offered', 'Lời mời nhận việc'],
  ['hired', 'Đã tuyển'],
  ['rejected', 'Từ chối'],
]);

export function getAtsStageLabel(name) {
  return stageLabels.get(name?.trim().toLowerCase()) ?? name;
}
