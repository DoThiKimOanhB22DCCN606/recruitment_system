import React, { useState } from 'react';
import { useParams, useNavigate, useLocation } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Box, Typography, Card, CardContent, Chip, Stack, Divider, Button, Tooltip, Alert } from '@mui/material';
import { jobApi } from '../../api/jobApi';
import { atsApi } from '../../api/atsApi';
import { useAuth } from '../../context/AuthContext';
import { LoadingState, ErrorState } from '../../components/common/LoadingState';
import StatusChip from '../../components/common/StatusChip';
import ApplyModal from '../../components/job/ApplyModal';
import { EMPLOYMENT_TYPES, EXPERIENCE_LEVELS, WORK_TYPES, getJobOptionLabel } from '../../utils/jobOptions';
import { formatMoney } from '../../utils/money';
import JobCompanyHeader from '../../components/job/JobCompanyHeader';

// Detail blocks styled like the reference job panel: white rounded blocks on a light grey area.
const sectionSx = { bgcolor: 'background.paper', borderRadius: 2, p: 2, boxShadow: (theme) => theme.customShadows.sm };
const sectionTitleSx = { fontWeight: 600, color: 'grey.900', mb: 1 };
const sectionBodySx = { color: 'grey.700', lineHeight: 1.7 };

export default function JobDetailPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const { user, isAuthenticated, role } = useAuth();
  const [openApplication, setOpenApplication] = useState(null);
  const isCandidate = role === 'CANDIDATE';
  const applicationKey = ['candidate-has-applied', user?.userId, id];
  const modalKey = `${user?.userId ?? ''}:${id}`;
  const applicationCheck = useQuery({
    queryKey: applicationKey,
    queryFn: () => atsApi.hasCandidateApplied(id),
    enabled: isCandidate,
    staleTime: 0,
  });
  const applied = applicationCheck.data === true;
  const checkingApplication = applicationCheck.isFetching || applicationCheck.isPending;

  const markApplied = () => {
    queryClient.cancelQueries({ queryKey: applicationKey, exact: true });
    queryClient.setQueryData(applicationKey, true);
  };

  const { data: job, isLoading, isError } = useQuery({
    queryKey: ['job', id],
    queryFn: () => jobApi.getById(id),
  });

  if (isLoading) return <LoadingState label="Đang tải chi tiết việc làm..." />;
  if (isError || !job) return <ErrorState />;

  const isEmployer = role === 'HR_ADMIN' || role === 'RECRUITER' || role === 'SYS_ADMIN';
  const isClosed = job.status === 'CLOSED';

  const handleApplyClick = () => {
    if (!isAuthenticated) {
      navigate('/login', { state: { from: location } });
      return;
    }
    if (isClosed || checkingApplication || applicationCheck.data !== false || applicationCheck.isError) return;
    setOpenApplication(modalKey);
  };

  return (
    <Card>
      <CardContent sx={{ p: { xs: 2, sm: 3 } }}>
        <Stack direction="row" justifyContent="space-between" alignItems="flex-start">
          <JobCompanyHeader job={job} logoSize={72}>
            <Typography variant="h4" fontWeight={700}>{job.title}</Typography>
          </JobCompanyHeader>
          <StatusChip status={job.status} />
        </Stack>

        {isClosed && <Alert severity="info" sx={{ mt: 2 }}>Vị trí này đã ngừng tuyển. Các hồ sơ đã nộp vẫn được giữ nguyên.</Alert>}

        <Stack direction="row" spacing={1} sx={{ my: 2, flexWrap: 'wrap' }}>
          {job.employmentType && <Chip label={getJobOptionLabel(EMPLOYMENT_TYPES, job.employmentType)} />}
          {job.experienceLevel && <Chip label={getJobOptionLabel(EXPERIENCE_LEVELS, job.experienceLevel)} variant="outlined" />}
          {job.workType && (
            <Chip
              label={getJobOptionLabel(WORK_TYPES, job.workType)}
              color={job.workType === 'REMOTE' ? 'secondary' : job.workType === 'HYBRID' ? 'primary' : 'default'}
            />
          )}
          {job.salaryMin && job.salaryMax && (
            <Chip label={`${formatMoney(job.salaryMin)} - ${formatMoney(job.salaryMax)} ${job.salaryCurrency}`} />
          )}
          {(job.skills || []).map((s) => <Chip key={s} label={s} variant="outlined" />)}
        </Stack>

        <Divider sx={{ my: 2 }} />

        <Stack spacing={2} sx={{ bgcolor: 'grey.50', borderRadius: 2, p: { xs: 1.5, sm: 2.5 } }}>
          <Box sx={sectionSx}>
            <Typography variant="subtitle1" sx={sectionTitleSx}>Mô tả công việc</Typography>
            <Typography whiteSpace="pre-line" variant="body2" sx={sectionBodySx}>{job.description}</Typography>
          </Box>

          {job.requirements && (
            <Box sx={sectionSx}>
              <Typography variant="subtitle1" sx={sectionTitleSx}>Yêu cầu</Typography>
              <Typography whiteSpace="pre-line" variant="body2" sx={sectionBodySx}>{job.requirements}</Typography>
            </Box>
          )}

          {job.benefits && (
            <Box sx={sectionSx}>
              <Typography variant="subtitle1" sx={sectionTitleSx}>Quyền lợi</Typography>
              <Typography whiteSpace="pre-line" variant="body2" sx={sectionBodySx}>{job.benefits}</Typography>
            </Box>
          )}
        </Stack>

        {isCandidate && applied ? (
          <Button variant="contained" size="large" disabled sx={{ mt: 2, fontWeight: 700 }}>
            Đã nộp đơn ứng tuyển
          </Button>
        ) : isClosed ? (
          <Button variant="outlined" size="large" disabled sx={{ mt: 2 }}>
            Vị trí này đã ngừng tuyển
          </Button>
        ) : isEmployer ? (
          <Tooltip title="Tài khoản Nhà tuyển dụng không thể nộp đơn ứng tuyển">
            <span>
              <Button variant="contained" size="large" disabled sx={{ mt: 2 }}>
                Ứng tuyển ngay
              </Button>
            </span>
          </Tooltip>
        ) : isCandidate ? (
          <Button
            variant="contained"
            size="large"
            sx={{ mt: 2, fontWeight: 700 }}
            onClick={handleApplyClick}
            disabled={checkingApplication || applicationCheck.isError || applicationCheck.data !== false}
          >
            {checkingApplication ? 'Đang kiểm tra hồ sơ…' : 'Ứng tuyển ngay'}
          </Button>
        ) : (
          <Tooltip title="Chỉ tài khoản Candidate mới được nộp hồ sơ">
            <span>
              <Button variant="contained" size="large" disabled sx={{ mt: 2 }}>
                Chỉ Candidate được ứng tuyển
              </Button>
            </span>
          </Tooltip>
        )}

        {isCandidate && !isClosed && !applied && applicationCheck.isError && (
          <Alert severity="warning" sx={{ mt: 2 }} action={
            <Button color="inherit" onClick={() => applicationCheck.refetch()} disabled={applicationCheck.isFetching}>
              Thử lại
            </Button>
          }>
            Chưa kiểm tra được bạn đã nộp hồ sơ hay chưa.
          </Alert>
        )}

        {isCandidate && (
          <ApplyModal
            key={modalKey}
            open={openApplication === modalKey}
            onClose={() => setOpenApplication(null)}
            job={job}
            onSuccess={markApplied}
            onAlreadyApplied={markApplied}
            alreadyApplied={applied}
          />
        )}
      </CardContent>
    </Card>
  );
}
