import { apiClient } from './axiosClient';

export const notificationApi = {
  getNotifications: () => apiClient.get('/api/v1/notifications'),
  markAsRead: (id) => apiClient.patch(`/api/v1/notifications/${id}/read`),
  markAllAsRead: () => apiClient.patch('/api/v1/notifications/read-all'),
  getUnreadCount: () => apiClient.get('/api/v1/notifications/unread-count'),
};

export async function readNotificationStream(signal, onUpdate) {
  const token = localStorage.getItem('accessToken');
  if (!token) return;
  const response = await fetch('/api/v1/notifications/stream', {
    headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
    signal,
  });
  if (response.status === 401) {
    // Reuse the API client's session refresh before reconnecting the stream.
    await notificationApi.getUnreadCount();
    return;
  }
  if (!response.ok || !response.headers.get('content-type')?.includes('text/event-stream')) {
    throw new Error('Không kết nối được với luồng thông báo.');
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  try {
    while (!signal.aborted) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const events = buffer.split(/\r?\n\r?\n/);
      buffer = events.pop();
      for (const event of events) {
        if (/^data:\s*(ready|changed)\s*$/m.test(event)) onUpdate();
      }
    }
  } finally {
    reader.releaseLock();
  }
}
