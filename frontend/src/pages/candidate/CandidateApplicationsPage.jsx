import React, { useState, useEffect } from 'react';
import {
  Container,
  Typography,
  Paper,
  Button,
  Chip,
  Box,
  CircularProgress,
  Alert,
  Card,
  Stack,
  Step,
  StepLabel,
  Stepper,
  Tab,
  Tabs,
} from '@mui/material';
import { Link as RouterLink } from 'react-router-dom';
import { atsApi } from '../../api/atsApi';
import { jobApi } from '../../api/jobApi';
import { companyApi } from '../../api/companyApi';
import { candidateApi } from '../../api/candidateApi';
import JobCompanyHeader from '../../components/job/JobCompanyHeader';
import { formatDate, formatRelative } from '../../utils/jobFormat';

const STEPS = ['Đã nộp', 'Đang xem xét', 'Phỏng vấn', 'Mời nhận việc', 'Kết quả'];

const TABS = [
  { value: 'all', label: 'Tất cả', match: () => true },
  { value: 'active', label: 'Đang xử lý', match: (app) => app.status === 'ACTIVE' },
  { value: 'hired', label: 'Trúng tuyển', match: (app) => app.status === 'HIRED' },
  { value: 'rejected', label: 'Chưa phù hợp', match: (app) => app.status === 'REJECTED' },
];

/** Index of the pipeline step an application is on, from its ATS stage name (English or Vietnamese). */
function stepIndex(application) {
  if (application.status === 'HIRED' || application.status === 'REJECTED') return 4;
  const stage = (application.currentStageName || application.stageName || '').trim().toLowerCase();
  if (['screening', 'sàng lọc'].includes(stage)) return 1;
  if (['interviewing', 'interview', 'phỏng vấn'].includes(stage)) return 2;
  if (['offered', 'offer', 'mời nhận việc'].includes(stage)) return 3;
  return 0;
}

function statusChip(application) {
  if (application.status === 'HIRED') return <Chip label="Trúng tuyển" color="success" size="small" />;
  if (application.status === 'REJECTED') return <Chip label="Chưa phù hợp" size="small" />;
  const labels = [
    ['Đã nộp hồ sơ', 'primary'],
    ['Đang xem xét hồ sơ', 'info'],
    ['Đang phỏng vấn', 'warning'],
    ['Chờ bạn phản hồi thư mời', 'secondary'],
  ];
  const [label, color] = labels[stepIndex(application)] || labels[1];
  return <Chip label={label} color={color} size="small" />;
}

function ApplicationCard({ app }) {
  const step = stepIndex(app);
  const rejected = app.status === 'REJECTED';
  const resultLabel = app.status === 'HIRED' ? 'Trúng tuyển' : rejected ? 'Chưa phù hợp' : STEPS[4];
  return (
    <Card sx={{ p: { xs: 2, sm: 2.5 }, borderRadius: 2, border: '1px solid', borderColor: 'divider' }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" gap={1.5}>
        <JobCompanyHeader job={{ tenantId: app.tenantId, companyName: app.companyName }}>
          <Typography
            component={RouterLink}
            to={`/jobs/${app.jobId}`}
            variant="subtitle1"
            fontWeight={700}
            color="text.primary"
            sx={{ textDecoration: 'none', '&:hover': { color: 'primary.main' } }}
          >
            {app.jobTitle || 'Tin tuyển dụng không còn tồn tại'}
          </Typography>
        </JobCompanyHeader>
        <Box sx={{ flexShrink: 0 }}>{statusChip(app)}</Box>
      </Stack>

      <Stepper activeStep={step} alternativeLabel sx={{ mt: 2.5, display: { xs: 'none', sm: 'flex' } }}>
        {STEPS.map((label, index) => (
          <Step key={label} completed={index < step || (index === 4 && app.status === 'HIRED')}>
            <StepLabel error={index === 4 && rejected}>{index === 4 ? resultLabel : label}</StepLabel>
          </Step>
        ))}
      </Stepper>

      <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 2 }}>
        {[
          app.appliedAt && `Ứng tuyển ${formatRelative(app.appliedAt).toLowerCase()} (${formatDate(app.appliedAt)})`,
          app.cvFileName && `CV: ${app.cvFileName}`,
          app.updatedAt && `Cập nhật ${formatRelative(app.updatedAt).toLowerCase()}`,
        ].filter(Boolean).join(' · ')}
      </Typography>
    </Card>
  );
}

export default function CandidateApplicationsPage() {
  const [applications, setApplications] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState('all');

  const fetchApplications = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await atsApi.getCandidateApplications();
      const items = (Array.isArray(data) ? data : data?.content || [])
        .filter((application) => application.status !== 'WITHDRAWN');
      const jobIds = [...new Set(items.map((application) => application.jobId).filter(Boolean))];
      const tenantIds = [...new Set(items.map((application) => application.tenantId).filter(Boolean))];
      const [jobEntries, brandEntries, cvs] = await Promise.all([
        Promise.all(jobIds.map(async (jobId) => {
          try {
            return [jobId, await jobApi.getJobById(jobId)];
          } catch {
            return [jobId, null];
          }
        })),
        Promise.all(tenantIds.map(async (tenantId) => {
          try {
            return [tenantId, await companyApi.getBrandByTenant(tenantId)];
          } catch {
            return [tenantId, null];
          }
        })),
        candidateApi.listCvs().catch(() => []),
      ]);
      const jobsById = new Map(jobEntries);
      const brandsByTenantId = new Map(brandEntries);
      const cvNames = new Map((Array.isArray(cvs) ? cvs : []).map((cv) => [String(cv.id), cv.fileName]));
      setApplications(items
        .map((application) => {
          const job = jobsById.get(application.jobId);
          const brand = brandsByTenantId.get(application.tenantId);
          return {
            ...application,
            jobTitle: job?.title || application.jobTitle,
            companyName: brand?.name || job?.companyName || application.companyName,
            cvFileName: application.cvFileName || cvNames.get(String(application.cvId)),
          };
        })
        .sort((a, b) => String(b.appliedAt || '').localeCompare(String(a.appliedAt || ''))));
    } catch (err) {
      setError(err.message || 'Không thể tải danh sách hồ sơ ứng tuyển.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchApplications();
  }, []);

  const current = TABS.find((item) => item.value === tab) || TABS[0];
  const visible = applications.filter(current.match);

  return (
    <Container maxWidth="lg" disableGutters sx={{ ml: 0 }}>
      <Typography variant="h5" fontWeight={700} gutterBottom>
        Việc làm đã ứng tuyển
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        Theo dõi tiến trình của từng hồ sơ, từ lúc nộp đến khi có kết quả.
      </Typography>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      ) : applications.length === 0 ? (
        <Paper sx={{ p: 6, textAlign: 'center', borderRadius: 2 }}>
          <Typography color="text.secondary" gutterBottom>
            Bạn chưa ứng tuyển việc làm nào.
          </Typography>
          <Button component={RouterLink} to="/" variant="contained" sx={{ mt: 2 }}>
            Tìm việc làm
          </Button>
        </Paper>
      ) : (
        <>
          <Tabs value={tab} onChange={(_, value) => setTab(value)} sx={{ mb: 2, borderBottom: 1, borderColor: 'divider' }}>
            {TABS.map((item) => (
              <Tab
                key={item.value}
                value={item.value}
                label={`${item.label} (${applications.filter(item.match).length})`}
                sx={{ textTransform: 'none', fontWeight: 600 }}
              />
            ))}
          </Tabs>
          <Stack spacing={1.5}>
            {visible.map((app) => <ApplicationCard key={app.id} app={app} />)}
            {visible.length === 0 && (
              <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
                Không có hồ sơ nào ở mục này.
              </Typography>
            )}
          </Stack>
        </>
      )}
    </Container>
  );
}
