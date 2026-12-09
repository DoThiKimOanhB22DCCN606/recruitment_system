import React from 'react';
import { Box, Paper, Stack, Typography } from '@mui/material';
import { SHELL_GAP } from './Sidebar';

export const TOPBAR_HEIGHT = 60;

/** Floating white top bar (reference Navbar): optional leading control, page title, actions on the right. */
export default function TopBar({ offsetLeft = 0, leading, title, actions }) {
  return (
    <Box
      component="header"
      sx={{
        position: 'fixed', top: 0, right: 0, left: offsetLeft, zIndex: (theme) => theme.zIndex.appBar,
        p: `${SHELL_GAP}px`, pl: offsetLeft ? 0 : `${SHELL_GAP}px`,
        transition: 'left 0.3s ease-in-out',
      }}
    >
      <Paper
        elevation={8}
        sx={{
          height: TOPBAR_HEIGHT, px: { xs: 1.5, sm: 2 }, display: 'flex', alignItems: 'center', gap: 1.5,
          border: 1,
          borderColor: 'brand.surfaceBorder',
        }}
      >
        {leading}
        <Box sx={{ flex: 1, minWidth: 0 }}>
          {title && (
            <Typography noWrap sx={{ fontWeight: 700, fontSize: { xs: '1.125rem', sm: '1.375rem' } }}>
              {title}
            </Typography>
          )}
        </Box>
        <Stack direction="row" spacing={1} alignItems="center" sx={{ flexShrink: 0 }}>
          {actions}
        </Stack>
      </Paper>
    </Box>
  );
}
