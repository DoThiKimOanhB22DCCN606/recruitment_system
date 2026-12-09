import React from 'react';
import { Box, CircularProgress, Typography } from '@mui/material';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';

export function LoadingState({ label = 'Đang tải...' }) {
  return (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, py: 6, justifyContent: 'center' }}>
      <CircularProgress size={22} />
      <Typography color="text.secondary">{label}</Typography>
    </Box>
  );
}

export function ErrorState({ message }) {
  return (
    <Box sx={{ py: 6, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 1, textAlign: 'center' }}>
      <ErrorOutlineIcon sx={{ fontSize: 48, color: 'grey.300' }} />
      <Typography color="error">{message || 'Đã xảy ra lỗi. Vui lòng thử lại.'}</Typography>
    </Box>
  );
}
