import React from 'react';
import { Box, Paper, Typography } from '@mui/material';

/**
 * White rounded surface used to group page content (reference card / table container).
 * Without `padding` the content touches the edges, which suits tables.
 */
export default function SectionCard({ title, actions, padding = 0, children, sx, ...props }) {
  return (
    <Paper elevation={1} sx={{ overflow: 'hidden', ...sx }} {...props}>
      {(title || actions) && (
        <Box
          sx={{
            px: 2.5, py: 1.75, display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1,
            borderBottom: 1, borderColor: 'divider',
          }}
        >
          <Typography variant="subtitle1" fontWeight={600}>{title}</Typography>
          {actions}
        </Box>
      )}
      <Box sx={{ p: padding, overflowX: 'auto' }}>{children}</Box>
    </Paper>
  );
}
