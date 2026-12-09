import React from 'react';
import { Box, Paper } from '@mui/material';
import { BrandLogo } from './Sidebar';

/** Centered auth card (reference Login): brand logo above a white rounded card. */
export default function AuthCard({ maxWidth = 448, children }) {
  return (
    <Box sx={{ width: '100%', maxWidth }}>
      <Box sx={{ display: 'flex', justifyContent: 'center', mb: 3 }}>
        <BrandLogo to="/" />
      </Box>
      <Paper elevation={1} sx={{ p: { xs: 3, sm: 4 } }}>
        {children}
      </Paper>
    </Box>
  );
}
