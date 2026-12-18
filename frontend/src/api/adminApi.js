import { apiClient } from './axiosClient';

const adminBase = '/api/v1/admin';

export const adminApi = {
  getCompanyRegistrations: () => apiClient.get(`${adminBase}/company-registrations`),
  approveCompanyRegistration: (id) => apiClient.post(`${adminBase}/company-registrations/${id}/approve`),
  rejectCompanyRegistration: (id, reason) => apiClient.post(`${adminBase}/company-registrations/${id}/reject`, { reason }),
  getTenants: () => apiClient.get(`${adminBase}/tenants`),
  createTenant: (tenant) => apiClient.post(`${adminBase}/tenants`, tenant),
  updateTenant: (id, tenant) => apiClient.put(`${adminBase}/tenants/${id}`, tenant),
  deleteTenant: (id) => apiClient.delete(`${adminBase}/tenants/${id}`),
  suspendTenant: (id) => apiClient.patch(`${adminBase}/tenants/${id}/suspend`),
  activateTenant: (id) => apiClient.patch(`${adminBase}/tenants/${id}/activate`),
  getAuditLogs: (params, signal) => apiClient.get(`${adminBase}/audit-logs`, { params, signal }),
  getAtsAuditLogs: (params, signal) => apiClient.get(`${adminBase}/audit-logs/ats`, { params, signal }),
};
