import React, { useState, useEffect } from 'react';
import { formatDateTime } from '../../utils/dates';
import {
  Typography,
  Paper,
  List,
  ListItem,
  Button,
  Stack,
  Box,
  CircularProgress,
  Alert,
  Divider,
  IconButton,
} from '@mui/material';
import NotificationsActiveIcon from '@mui/icons-material/NotificationsActive';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import DoneAllIcon from '@mui/icons-material/DoneAll';
import { notificationApi } from '../../api/notificationApi';
import { Link as RouterLink } from 'react-router-dom';

export default function NotificationCenterPage() {
  const [notifications, setNotifications] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const fetchNotifications = async (showLoading = false) => {
    if (showLoading) setLoading(true);
    try {
      const res = await notificationApi.getNotifications();
      setNotifications(Array.isArray(res) ? res : res?.content || []);
      setError('');
    } catch (e) {
      setError(e.message || 'Không thể tải thông báo. Vui lòng thử lại.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchNotifications(true);
    const refresh = () => fetchNotifications();
    window.addEventListener('notifications-updated', refresh);
    return () => window.removeEventListener('notifications-updated', refresh);
  }, []);

  const handleMarkAllRead = async () => {
    try {
      await notificationApi.markAllAsRead();
      window.dispatchEvent(new Event('notifications-updated'));
    } catch (e) {
      setError(e.message || 'Không thể đánh dấu đã đọc tất cả.');
    }
  };

  const handleMarkRead = async (id) => {
    try {
      await notificationApi.markAsRead(id);
      window.dispatchEvent(new Event('notifications-updated'));
    } catch (e) {
      setError(e.message || 'Không thể đánh dấu thông báo đã đọc.');
    }
  };

  return (
    <Box sx={{ width: '100%', minWidth: 0 }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}
        justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} sx={{ mb: 2 }}>
        <Typography variant="h5" fontWeight={700}>
          Trung tâm thông báo
        </Typography>
        {notifications.some(item => !item.read) && (
          <Button
            variant="outlined"
            startIcon={<DoneAllIcon />}
            onClick={handleMarkAllRead}
          >
            Đánh dấu tất cả là đã đọc
          </Button>
        )}
      </Stack>

      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      ) : notifications.length === 0 ? (
        <Paper sx={{ p: 6, textAlign: 'center', borderRadius: 2 }}>
          <NotificationsActiveIcon sx={{ fontSize: 48, color: 'text.secondary', mb: 1 }} />
          <Typography color="text.secondary">Bạn không có thông báo mới nào.</Typography>
        </Paper>
      ) : (
        <Paper elevation={2} sx={{ borderRadius: 2, overflow: 'hidden' }}>
          <List disablePadding>
            {notifications.map((item, idx) => (
              <React.Fragment key={item.id || idx}>
                <ListItem
                  sx={{
                    bgcolor: item.read ? 'inherit' : 'brand.unreadBg',
                    borderLeft: 3,
                    borderLeftColor: item.read ? 'transparent' : 'primary.main',
                    display: 'grid',
                    gridTemplateColumns: { xs: 'auto minmax(0, 1fr) auto', md: 'auto minmax(0, 1fr) 150px 40px' },
                    alignItems: 'start',
                    columnGap: { xs: 1, sm: 2 },
                    rowGap: 0.75,
                    px: { xs: 1.5, sm: 2.5 },
                    py: 2,
                  }}
                >
                  <NotificationsActiveIcon color={item.read ? 'disabled' : 'primary'} sx={{ mt: 0.25 }} />
                  <Box sx={{ overflowWrap: 'anywhere' }}>
                    <Typography variant="subtitle1" fontWeight={item.read ? 500 : 700} sx={{ lineHeight: 1.5 }}>
                      {item.title}
                    </Typography>
                    <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, maxWidth: '90ch', whiteSpace: 'pre-line' }}>
                      {item.message}
                    </Typography>
                    {item.entityType === 'COMPANY_REGISTRATION' && (
                      <Button component={RouterLink} to="/admin/tenants" size="small" sx={{ mt: 0.5, px: 0 }}>
                        Xem đăng ký doanh nghiệp
                      </Button>
                    )}
                  </Box>
                  <Typography variant="body2" color="text.secondary" sx={{
                    gridColumn: { xs: '2 / -1', md: 3 }, textAlign: { xs: 'left', md: 'right' },
                    whiteSpace: { md: 'nowrap' }, mt: { md: 0.25 },
                  }}>
                    {item.createdAt ? formatDateTime(item.createdAt, true) : 'Vừa xong'}
                  </Typography>
                  {!item.read && (
                    <IconButton
                      title="Đánh dấu đã đọc"
                      aria-label={`Đánh dấu đã đọc: ${item.title}`}
                      sx={{ gridRow: 1, gridColumn: '-2', mt: -1, justifySelf: 'end' }}
                      onClick={() => handleMarkRead(item.id)}
                    >
                      <CheckCircleIcon color="primary" />
                    </IconButton>
                  )}
                </ListItem>
                {idx < notifications.length - 1 && <Divider />}
              </React.Fragment>
            ))}
          </List>
        </Paper>
      )}
    </Box>
  );
}
