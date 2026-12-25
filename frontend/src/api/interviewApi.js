import { apiClient } from './axiosClient';

export const interviewApi = {
  schedule: (data) => apiClient.post('/api/v1/interviews', data),
  getInterviews: (params = {}) => {
    const qs = new URLSearchParams(params).toString();
    return apiClient.get(`/api/v1/interviews${qs ? '?' + qs : ''}`);
  },
  getMyInterviews: () => apiClient.get('/api/v1/interviews/mine'),
  requestReschedule: (id, payload) => apiClient.post(`/api/v1/interviews/${id}/request-reschedule`, payload),
  decline: (id, payload) => apiClient.post(`/api/v1/interviews/${id}/decline`, payload),
  selectTimeSlot: (id, slotIndex, updatedAt) => apiClient.post(`/api/v1/interviews/${id}/select-slot`, { slotIndex, updatedAt }),
  getInterviewById: (id) => apiClient.get(`/api/v1/interviews/${id}`),
  update: (id, data) => apiClient.patch(`/api/v1/interviews/${id}`, data),
  cancel: (id) => apiClient.patch(`/api/v1/interviews/${id}/cancel`),
  submitFeedback: (id, feedback) => apiClient.post(`/api/v1/interviews/${id}/feedback`, feedback),
  getFeedbacks: (id) => apiClient.get(`/api/v1/interviews/${id}/feedback`),
};
