import React from 'react';
import { NavLink, Link as RouterLink, useLocation } from 'react-router-dom';
import {
  Box, Drawer, IconButton, List, ListItemButton, ListItemIcon, ListItemText, Paper, Tooltip, Typography,
} from '@mui/material';
import MenuIcon from '@mui/icons-material/Menu';
import { isNavItemActive } from './navConfig';

export const SIDEBAR_EXPANDED = 320;
export const SIDEBAR_COLLAPSED = 88;
export const SHELL_GAP = 16;

export function BrandLogo({ collapsed = false, to = '/' }) {
  return (
    <Box
      component={RouterLink}
      to={to}
      sx={{ display: 'flex', alignItems: 'center', gap: 1, textDecoration: 'none', color: 'text.primary', minWidth: 0 }}
    >
      <Box component="img" src="/logo.svg" alt="" sx={{ width: 28, height: 28, flexShrink: 0 }} />
      {!collapsed && (
        <Typography variant="h6" noWrap sx={{ fontWeight: 800, letterSpacing: -0.3 }}>
          RMS <Box component="span" sx={{ color: 'primary.main' }}>Portal</Box>
        </Typography>
      )}
    </Box>
  );
}

function NavItems({ items, collapsed, onNavigate }) {
  const { pathname } = useLocation();
  return (
    <List
      disablePadding
      sx={{
        flex: 1, px: 1.5, py: 1, overflowY: 'auto',
        scrollbarWidth: 'none', '&::-webkit-scrollbar': { display: 'none' },
      }}
    >
      {items.map((item) => {
        const active = isNavItemActive(item, pathname);
        const button = (
          <ListItemButton
            component={NavLink}
            to={item.to}
            onClick={onNavigate}
            selected={active}
            sx={{
              borderRadius: '6px',
              my: 0.5,
              px: 1.5,
              minHeight: collapsed ? 44 : 48,
              justifyContent: collapsed ? 'center' : 'flex-start',
              color: 'grey.900',
              '&:hover': { bgcolor: 'grey.100' },
              '&.Mui-selected, &.Mui-selected:hover': { bgcolor: 'brand.activeBg', color: 'brand.activeText' },
            }}
          >
            <ListItemIcon sx={{ minWidth: 0, mr: collapsed ? 0 : 1.5, color: 'inherit' }}>
              {item.icon}
            </ListItemIcon>
            {!collapsed && (
              <ListItemText
                primary={item.label}
                sx={{ my: 0.5 }}
                primaryTypographyProps={{ fontSize: '1rem', lineHeight: 1.4, fontWeight: active ? 600 : 500 }}
              />
            )}
          </ListItemButton>
        );
        return collapsed ? (
          <Tooltip key={item.to} title={item.label} placement="right">{button}</Tooltip>
        ) : (
          <React.Fragment key={item.to}>{button}</React.Fragment>
        );
      })}
    </List>
  );
}

function SidebarPanel({ items, collapsed, onToggle, onNavigate, homePath }) {
  return (
    <Paper
      elevation={8}
      sx={{ height: '100%', display: 'flex', flexDirection: 'column', overflow: 'hidden', border: 1, borderColor: 'brand.surfaceBorder' }}
    >
      <Box
        sx={{
          display: 'flex', alignItems: 'center', p: 2, minHeight: 64,
          justifyContent: collapsed ? 'center' : 'space-between',
        }}
      >
        {!collapsed && <BrandLogo to={homePath} />}
        {onToggle && (
          <IconButton onClick={onToggle} aria-label={collapsed ? 'Mở rộng menu' : 'Thu gọn menu'} size="small">
            <MenuIcon />
          </IconButton>
        )}
      </Box>
      <NavItems items={items} collapsed={collapsed} onNavigate={onNavigate} />
      {!collapsed && (
        <Box sx={{ p: 1.5, borderTop: 1, borderColor: 'divider', textAlign: 'center' }}>
          <Typography variant="caption" color="text.secondary">
            © 2026 Recruitment Management System
          </Typography>
        </Box>
      )}
    </Paper>
  );
}

export default function Sidebar({ items, collapsed, onToggle, isDesktop, mobileOpen, onMobileClose, homePath }) {
  if (!isDesktop) {
    return (
      <Drawer
        open={mobileOpen}
        onClose={onMobileClose}
        PaperProps={{ sx: { width: SIDEBAR_EXPANDED, maxWidth: '100%', bgcolor: 'transparent', boxShadow: 'none', border: 0, p: 2 } }}
      >
        <SidebarPanel items={items} collapsed={false} onNavigate={onMobileClose} homePath={homePath} />
      </Drawer>
    );
  }

  const width = collapsed ? SIDEBAR_COLLAPSED : SIDEBAR_EXPANDED;
  return (
    <Box
      component="aside"
      sx={{
        position: 'fixed', top: 0, left: 0, bottom: 0, zIndex: (theme) => theme.zIndex.appBar + 1,
        width, p: `${SHELL_GAP}px`, transition: 'width 0.3s ease-in-out',
      }}
    >
      <SidebarPanel items={items} collapsed={collapsed} onToggle={onToggle} homePath={homePath} />
    </Box>
  );
}
