import { apiClient } from './axiosClient';

// ATS stores a numeric job id as new UUID(0L, jobId), so the last group is the id in HEX
// (job 91001 -> ...-000000016379). Padding the decimal digits only works for ids 0-9.
export const toAtsJobId = (jobId) => {
  const value = String(jobId);
  return /^\d+$/.test(value)
    ? `00000000-0000-0000-0000-${BigInt(value).toString(16).padStart(12, '0')}`
    : value;
};

export const atsApi = {
  apply: (data, idempotencyKey) => {
    const key =
      idempotencyKey ||
      (typeof crypto !== 'undefined' && crypto.randomUUID
        ? crypto.randomUUID()
        : '00000000-0000-4000-8000-' + Date.now().toString(16).padStart(12, '0'));
    return apiClient.post('/api/v1/applications', data, {
      headers: { 'Idempotency-Key': key },
    });
  },
  getBoard: (jobId) => apiClient.get(`/api/v1/employer/jobs/${toAtsJobId(jobId)}/ats`),
  getStageApplications: (jobId, stageId, page = 0) =>
    apiClient.get(`/api/v1/employer/jobs/${toAtsJobId(jobId)}/ats/stages/${stageId}/applications`, {
      params: { page, size: 50 },
    }),
  // AI ranking scores every applicant against the job, so allow longer than the default timeout.
  getRankedMatches: (jobId) => apiClient.get(`/api/v1/employer/jobs/${toAtsJobId(jobId)}/ats/matches`, { timeout: 120000 }),
  getMatchExplanation: (jobId, applicationId) =>
    apiClient.get(`/api/v1/employer/jobs/${toAtsJobId(jobId)}/ats/matches/${applicationId}/explanation`, { timeout: 60000 }),
  getApplication: (applicationId) => apiClient.get(`/api/v1/applications/${applicationId}`),
  getApplicationCv: (applicationId) => apiClient.get(`/api/v1/applications/${applicationId}/cv`, { responseType: 'blob' }),
  moveStage: (applicationId, data) => apiClient.patch(`/api/v1/applications/${applicationId}/stage`, data),
  getCandidateApplications: (page = 0, size = 20) => apiClient.get(`/api/v1/candidate/applications?page=${page}&size=${size}`),
  hasCandidateApplied: async (jobId) => {
    let page = 0;
    let totalPages;
    do {
      const result = await atsApi.getCandidateApplications(page, 50);
      if (result.content.some((application) => String(application.jobId) === String(jobId))) {
        return true;
      }
      totalPages = result.totalPages;
      page += 1;
    } while (page < totalPages);
    return false;
  },
  getApplicationHistory: (applicationId) => apiClient.get(`/api/v1/applications/${applicationId}/stage-history`),
};
