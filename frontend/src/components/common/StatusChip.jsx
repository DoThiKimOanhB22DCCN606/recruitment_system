import React from 'react';
import { Chip } from '@mui/material';

// Soft colour per job status (rendered as a reference pill by the theme's Chip overrides).
const COLORS = {
  DRAFT: 'default',
  PENDING_APPROVAL: 'warning',
  APPROVED: 'info',
  REJECTED: 'error',
  PUBLISHED: 'success',
  CLOSED: 'default',
};

const LABELS = {
  DRAFT: 'Nháp',
  PENDING_APPROVAL: 'Chờ duyệt',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Bị từ chối',
  PUBLISHED: 'Đã đăng',
  CLOSED: 'Đã ngừng tuyển',
};

export default function StatusChip({ status }) {
  return <Chip size="small" color={COLORS[status] || 'default'} label={LABELS[status] || status} />;
}
