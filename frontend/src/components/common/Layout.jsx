import React, { useState, useEffect } from 'react';
import {
  Typography,
  Button,
  Box,
  Stack,
  IconButton,
  Badge,
  Menu,
  MenuItem,
  Avatar,
  Divider,
  useMediaQuery,
} from '@mui/material';
import { useTheme } from '@mui/material/styles';
import { Link as RouterLink, matchPath, useNavigate, useLocation } from 'react-router-dom';
import MenuIcon from '@mui/icons-material/Menu';
import NotificationsNoneOutlinedIcon from '@mui/icons-material/NotificationsNoneOutlined';
import KeyboardArrowDownIcon from '@mui/icons-material/KeyboardArrowDown';
import PersonIcon from '@mui/icons-material/Person';
import { useAuth } from '../../context/AuthContext';
import { notificationApi, readNotificationStream } from '../../api/notificationApi';
import { candidateApi } from '../../api/candidateApi';
import { useQuery } from '@tanstack/react-query';
import Sidebar, { BrandLogo, SHELL_GAP, SIDEBAR_COLLAPSED, SIDEBAR_EXPANDED } from './Sidebar';
import TopBar, { TOPBAR_HEIGHT } from './TopBar';
import { AUTH_PATHS, navItemsForRole, titleForPath } from './navConfig';

const SIDEBAR_STATE_KEY = 'rms_sidebar_collapsed';

export default function Layout({ children }) {
  const { user, role, isAuthenticated, logout } = useAuth();
  const notificationUserId = user?.userId;
  const navigate = useNavigate();
  const location = useLocation();
  const isJobDetail = Boolean(matchPath('/jobs/:id', location.pathname));
  const theme = useTheme();
  const isDesktop = useMediaQuery(theme.breakpoints.up('md'));
  const [collapsed, setCollapsed] = useState(() => localStorage.getItem(SIDEBAR_STATE_KEY) === '1');
  const [mobileOpen, setMobileOpen] = useState(false);

  const toggleCollapsed = () => setCollapsed((value) => {
    localStorage.setItem(SIDEBAR_STATE_KEY, value ? '0' : '1');
    return !value;
  });

  const [anchorEl, setAnchorEl] = useState(null);
  const [unreadCount, setUnreadCount] = useState(0);
  const [candidateAvatarUrl, setCandidateAvatarUrl] = useState(null);
  const { data: candidateProfile } = useQuery({
    queryKey: ['candidate-profile'],
    queryFn: candidateApi.getProfile,
    enabled: role === 'CANDIDATE',
  });

  useEffect(() => {
    if (role !== 'CANDIDATE' || !candidateProfile?.avatarUrl) {
      setCandidateAvatarUrl(null);
      return;
    }
    let active = true;
    let url;
    candidateApi.getAvatar().then((blob) => {
      url = URL.createObjectURL(blob);
      if (active) setCandidateAvatarUrl(url);
      else URL.revokeObjectURL(url);
    }).catch(() => {});
    return () => { active = false; if (url) URL.revokeObjectURL(url); };
  }, [role, candidateProfile?.avatarUrl]);

  useEffect(() => {
    if (!isAuthenticated) {
      setUnreadCount(0);
      return undefined;
    }

    let active = true;
    let reconnectTimer;
    let retryDelay = 1000;
    let requestVersion = 0;
    const controller = new AbortController();
    const refreshUnreadCount = async () => {
      const version = ++requestVersion;
      try {
        const res = await notificationApi.getUnreadCount();
        if (active && version === requestVersion) setUnreadCount(Number(typeof res === 'number' ? res : res?.count) || 0);
      } catch {
        // Keep the last known count until the connection recovers.
      }
    };
    const connect = async () => {
      try {
        await readNotificationStream(controller.signal, () => {
          retryDelay = 1000;
          window.dispatchEvent(new Event('notifications-updated'));
        });
      } catch {
        // Reconnect when the browser or service is temporarily unavailable.
      }
      if (active && localStorage.getItem('accessToken')) {
        reconnectTimer = window.setTimeout(connect, retryDelay);
        retryDelay = Math.min(retryDelay * 2, 15_000);
      }
    };

    window.addEventListener('focus', refreshUnreadCount);
    window.addEventListener('notifications-updated', refreshUnreadCount);
    connect();
    return () => {
      active = false;
      controller.abort();
      window.clearTimeout(reconnectTimer);
      window.removeEventListener('focus', refreshUnreadCount);
      window.removeEventListener('notifications-updated', refreshUnreadCount);
    };
  }, [isAuthenticated, notificationUserId]);

  const handleMenuOpen = (e) => setAnchorEl(e.currentTarget);
  const handleMenuClose = () => setAnchorEl(null);

  const handleLogout = async () => {
    handleMenuClose();
    await logout();
    navigate('/login');
  };

  const isCandidate = role === 'CANDIDATE';
  const isEmployer = role === 'HR_ADMIN' || role === 'RECRUITER';
  const candidateName = candidateProfile?.fullName?.trim();
  const emailPrefix = candidateProfile?.email?.split('@')[0];
  const displayName = isCandidate
    ? (candidateName && candidateName.toLowerCase() !== emailPrefix?.toLowerCase()
        ? candidateName : 'Ứng viên')
    : (user?.fullName || user?.email);

  // Auth screens (login, register, ...) render as a full-screen centered card without the shell.
  if (AUTH_PATHS.includes(location.pathname)) {
    return (
      <Box
        component="main"
        sx={{
          minHeight: '100vh', bgcolor: 'background.default', display: 'flex',
          alignItems: 'center', justifyContent: 'center', px: 2, py: 4,
        }}
      >
        {children}
      </Box>
    );
  }

  const homePath = role === 'SYS_ADMIN' ? '/admin/tenants' : '/';
  const showSidebar = isAuthenticated;
  const sidebarWidth = showSidebar && isDesktop ? (collapsed ? SIDEBAR_COLLAPSED : SIDEBAR_EXPANDED) : 0;

  let leading = null;
  if (!showSidebar) {
    leading = <BrandLogo to={homePath} />;
  } else if (!isDesktop) {
    leading = (
      <IconButton onClick={() => setMobileOpen(true)} aria-label="Mở menu" edge="start">
        <MenuIcon />
      </IconButton>
    );
  }

  const actions = isAuthenticated ? (
    <>
      <IconButton
        component={RouterLink}
        to="/notifications"
        color="inherit"
        title="Thông báo"
        aria-label={`Thông báo, ${unreadCount} chưa đọc`}
      >
        <Badge badgeContent={unreadCount} color="error">
          <NotificationsNoneOutlinedIcon />
        </Badge>
      </IconButton>

      <Button
        onClick={handleMenuOpen}
        color="inherit"
        endIcon={<KeyboardArrowDownIcon sx={{ display: { xs: 'none', sm: 'block' } }} />}
        sx={{ textTransform: 'none', px: 1, gap: 0.5, '&:hover': { bgcolor: 'grey.100' } }}
      >
        <Avatar src={candidateAvatarUrl || undefined} sx={{ width: 32, height: 32, bgcolor: 'primary.main', fontSize: '0.875rem' }}>
          {role === 'CANDIDATE' ? <PersonIcon sx={{ color: 'white', fontSize: 20 }} /> : (user?.fullName?.[0] || 'U')}
        </Avatar>
        <Box sx={{ display: { xs: 'none', sm: 'flex' }, flexDirection: 'column', alignItems: 'flex-start', ml: 0.5, maxWidth: 200 }}>
          <Typography variant="body2" fontWeight={600} noWrap sx={{ maxWidth: '100%', lineHeight: 1.3 }}>
            {displayName}
          </Typography>
          <Typography variant="caption" color="text.secondary" noWrap sx={{ maxWidth: '100%', lineHeight: 1.3 }}>
            {user?.email}
          </Typography>
        </Box>
      </Button>

      <Menu
        anchorEl={anchorEl}
        open={Boolean(anchorEl)}
        onClose={handleMenuClose}
        transformOrigin={{ horizontal: 'right', vertical: 'top' }}
        anchorOrigin={{ horizontal: 'right', vertical: 'bottom' }}
        PaperProps={{ sx: { minWidth: 200 } }}
      >
        <Box sx={{ px: 2, py: 1 }}>
          <Typography variant="subtitle2" fontWeight={700}>
            {displayName}
          </Typography>
          <Typography variant="caption" color="text.secondary">
            {user?.email}
          </Typography>
        </Box>
        <Divider />
        {isCandidate && (
          <MenuItem component={RouterLink} to="/candidate/profile" onClick={handleMenuClose}>
            Hồ sơ cá nhân
          </MenuItem>
        )}
        {isEmployer && (
          <MenuItem component={RouterLink} to="/company/profile" onClick={handleMenuClose}>
            Thông tin doanh nghiệp
          </MenuItem>
        )}
        <MenuItem onClick={handleLogout} sx={{ color: 'error.main' }}>
          Đăng xuất
        </MenuItem>
      </Menu>
    </>
  ) : (
    <>
      <Button component={RouterLink} to="/login" variant="outlined" size="small" sx={{ fontWeight: 600 }}>
        Đăng nhập
      </Button>
      <Button component={RouterLink} to="/register" variant="contained" size="small" sx={{ fontWeight: 600 }}>
        Đăng ký
      </Button>
    </>
  );

  return (
    <Box sx={{ minHeight: '100vh', bgcolor: 'background.default' }}>
      {showSidebar && (
        <Sidebar
          items={navItemsForRole(role)}
          collapsed={collapsed}
          onToggle={toggleCollapsed}
          isDesktop={isDesktop}
          mobileOpen={mobileOpen}
          onMobileClose={() => setMobileOpen(false)}
          homePath={homePath}
        />
      )}

      <TopBar
        offsetLeft={sidebarWidth}
        leading={leading}
        title={showSidebar ? titleForPath(location.pathname) : null}
        actions={actions}
      />

      <Box
        component="main"
        sx={{
          ml: `${sidebarWidth}px`,
          pt: `${TOPBAR_HEIGHT + SHELL_GAP * 2}px`,
          pr: `${SHELL_GAP}px`,
          pl: sidebarWidth ? 0 : `${SHELL_GAP}px`,
          pb: 3,
          minWidth: 0,
          minHeight: '100vh',
          display: 'flex',
          flexDirection: 'column',
          transition: 'margin-left 0.3s ease-in-out',
        }}
      >
        {/* On small screens wide content (tables) scrolls inside the content area so the shell always fits. */}
        <Box sx={{ width: '100%', maxWidth: isJobDetail ? 'none' : 1600, flex: 1, minWidth: 0, overflowX: { xs: 'auto', md: 'visible' } }}>
          {children}
        </Box>
        {!showSidebar && (
          <Typography variant="caption" color="text.secondary" align="center" sx={{ display: 'block', pt: 3 }}>
            © 2026 Recruitment Management System
          </Typography>
        )}
      </Box>
    </Box>
  );
}
