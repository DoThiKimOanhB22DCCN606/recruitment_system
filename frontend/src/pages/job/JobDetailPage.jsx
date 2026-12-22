import React, { useState } from 'react';
import { useParams, useNavigate, useLocation } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Box, Typography, Card, CardContent, Chip, Stack, Divider, Button, Tooltip, Alert, Grid } from '@mui/material';
import CheckCircleOutlineIcon from '@mui/icons-material/CheckCircleOutline';
import PlaceOutlinedIcon from '@mui/icons-material/PlaceOutlined';
import ScheduleIcon from '@mui/icons-material/Schedule';
import PaidOutlinedIcon from '@mui/icons-material/PaidOutlined';
import { jobApi } from '../../api/jobApi';
import { atsApi } from '../../api/atsApi';
import { useAuth } from '../../context/AuthContext';
import { LoadingState, ErrorState } from '../../components/common/LoadingState';
import StatusChip from '../../components/common/StatusChip';
import ApplyModal from '../../components/job/ApplyModal';
import { EMPLOYMENT_TYPES, EXPERIENCE_LEVELS, WORK_TYPES, getJobOptionLabel } from '../../utils/jobOptions';
import JobCompanyHeader from '../../components/job/JobCompanyHeader';
import FormattedText, { textItems } from '../../components/common/FormattedText';
import { deadlineText, formatDate, formatRelative, formatSalaryRange } from '../../utils/jobFormat';

const EXPERIENCE_YEARS = { INTERN: 'Không yêu cầu', JUNIOR: '1 - 2 năm', MID: '2 - 5 năm', SENIOR: 'Trên 5 năm', LEAD: 'Trên 7 năm' };

function Section({ title, children }) {
  return (
    <Box>
      <Typography variant="h6" fontWeight={700} sx={{ mb: 1.25 }}>{title}</Typography>
      {children}
    </Box>
  );
}

function HeaderFact({ icon, label, value }) {
  return (
    <Stack direction="row" spacing={1.25} alignItems="center">
      <Box sx={{ display: 'flex', p: 1, borderRadius: '50%', bgcolor: 'primary.main', color: 'common.white' }}>{icon}</Box>
      <Box>
        <Typography variant="caption" color="text.secondary">{label}</Typography>
        <Typography variant="body2" fontWeight={700}>{value}</Typography>
      </Box>
    </Stack>
  );
}

function InfoRow({ label, value }) {
  if (!value) return null;
  return (
    <Stack direction="row" justifyContent="space-between" spacing={2} sx={{ py: 0.75 }}>
      <Typography variant="body2" color="text.secondary">{label}</Typography>
      <Typography variant="body2" fontWeight={600} textAlign="right">{value}</Typography>
    </Stack>
  );
}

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

  const salary = formatSalaryRange(job.salaryMin, job.salaryMax, job.salaryCurrency);
  const deadline = job.expiresAt && !isClosed ? deadlineText(job.expiresAt) : null;
  const highlights = textItems(job.benefits).slice(0, 3);

  return (
    <Grid container spacing={2.5} alignItems="flex-start">
      <Grid item xs={12} md={8}>
        <Card>
          <CardContent sx={{ p: { xs: 2, sm: 3 } }}>
            <Stack direction="row" justifyContent="space-between" alignItems="flex-start" spacing={2}>
              <JobCompanyHeader job={job} logoSize={72}>
                <Typography variant="h5" fontWeight={700}>{job.title}</Typography>
              </JobCompanyHeader>
              {(isEmployer || isClosed) && <StatusChip status={job.status} />}
            </Stack>

            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={{ xs: 1.5, sm: 4 }} sx={{ mt: 2.5 }}>
              <HeaderFact icon={<PaidOutlinedIcon fontSize="small" />} label="Mức lương" value={salary} />
              <HeaderFact icon={<PlaceOutlinedIcon fontSize="small" />} label="Địa điểm" value={job.location || 'Chưa cập nhật'} />
              <HeaderFact
                icon={<ScheduleIcon fontSize="small" />}
                label="Hạn nộp hồ sơ"
                value={job.expiresAt ? `${formatDate(job.expiresAt)}${deadline ? ` (${deadline.toLowerCase()})` : ''}` : 'Không giới hạn'}
              />
            </Stack>

            {isClosed && <Alert severity="info" sx={{ mt: 2 }}>Vị trí này đã ngừng tuyển. Các hồ sơ đã nộp vẫn được giữ nguyên.</Alert>}

            {(job.skills || []).length > 0 && (
              <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap" sx={{ mt: 2.5 }}>
                {job.skills.map((s) => <Chip key={s} label={s} variant="outlined" />)}
              </Stack>
            )}

            {highlights.length > 0 && (
              <Box sx={{ mt: 2.5, p: 2, borderRadius: 2, bgcolor: 'grey.50', border: '1px solid', borderColor: 'divider' }}>
                <Typography variant="subtitle2" fontWeight={700} sx={{ mb: 1 }}>Lý do nên gia nhập</Typography>
                <Stack spacing={0.75}>
                  {highlights.map((item) => (
                    <Stack key={item} direction="row" spacing={1} alignItems="flex-start">
                      <CheckCircleOutlineIcon fontSize="small" color="primary" sx={{ mt: '2px' }} />
                      <Typography variant="body2">{item}</Typography>
                    </Stack>
                  ))}
                </Stack>
              </Box>
            )}

            <Divider sx={{ my: 3 }} />

            <Stack spacing={3}>
              <Section title="Mô tả công việc"><FormattedText text={job.description} /></Section>
              {job.requirements && <Section title="Yêu cầu ứng viên"><FormattedText text={job.requirements} /></Section>}
              {job.benefits && <Section title="Quyền lợi"><FormattedText text={job.benefits} /></Section>}
            </Stack>
          </CardContent>
        </Card>
      </Grid>

      <Grid item xs={12} md={4} sx={{ position: { md: 'sticky' }, top: { md: 16 } }}>
        <Card>
          <CardContent sx={{ p: { xs: 2, sm: 2.5 } }}>
            <Typography variant="subtitle1" fontWeight={700} sx={{ mb: 1 }}>Thông tin chung</Typography>
            <Stack divider={<Divider flexItem />}>
              <InfoRow label="Cấp bậc" value={getJobOptionLabel(EXPERIENCE_LEVELS, job.experienceLevel)} />
              <InfoRow label="Kinh nghiệm" value={EXPERIENCE_YEARS[job.experienceLevel]} />
              <InfoRow label="Số lượng tuyển" value={job.vacancies ? `${job.vacancies} người` : null} />
              <InfoRow label="Hình thức" value={getJobOptionLabel(WORK_TYPES, job.workType)} />
              <InfoRow label="Loại hình" value={getJobOptionLabel(EMPLOYMENT_TYPES, job.employmentType)} />
              <InfoRow label="Lĩnh vực" value={job.categoryName} />
              <InfoRow label="Ngày đăng" value={job.publishedAt ? `${formatDate(job.publishedAt)} (${formatRelative(job.publishedAt).toLowerCase()})` : null} />
            </Stack>

            <Box sx={{ '& > .MuiButton-root, & > span, & > span > .MuiButton-root': { width: '100%', display: 'block' } }}>
            {isCandidate && applied ? (
              <Button variant="contained" size="large" disabled sx={{ mt: 2, fontWeight: 700 }}>
                Đã nộp đơn ứng tuyển
              </Button>
            ) : isClosed ? (
              <Button variant="outlined" size="large" disabled sx={{ mt: 2 }}>
                Vị trí này đã ngừng tuyển
              </Button>
            ) : isEmployer ? (
              <Tooltip title="Tài khoản nhà tuyển dụng không thể nộp hồ sơ">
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
              <Tooltip title="Đăng nhập bằng tài khoản ứng viên để nộp hồ sơ">
                <span>
                  <Button variant="contained" size="large" disabled sx={{ mt: 2 }}>
                    Chỉ tài khoản ứng viên được ứng tuyển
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
            </Box>
          </CardContent>
        </Card>
      </Grid>
    </Grid>
  );
}
