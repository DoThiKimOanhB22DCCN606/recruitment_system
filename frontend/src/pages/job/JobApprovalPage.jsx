import React, { useState } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Box, Typography, Table, TableHead, TableRow, TableCell, TableBody, Button, Stack,
  Alert, Dialog, DialogActions, DialogContent, DialogTitle, TextField,
} from '@mui/material';
import { jobApi } from '../../api/jobApi';
import { LoadingState, ErrorState } from '../../components/common/LoadingState';
import StatusChip from '../../components/common/StatusChip';
import PageHeader from '../../components/common/PageHeader';
import SectionCard from '../../components/common/SectionCard';

import FormattedText from '../../components/common/FormattedText';
import { EMPLOYMENT_TYPES, EXPERIENCE_LEVELS, WORK_TYPES, getJobOptionLabel } from '../../utils/jobOptions';
import { formatDate, formatSalaryRange } from '../../utils/jobFormat';

function JobPreview({ jobId, onClose }) {
  const { data: job, isLoading, isError, refetch } = useQuery({
    queryKey: ['employer-job-preview', jobId],
    queryFn: () => jobApi.getEmployerById(jobId),
    enabled: jobId != null,
    staleTime: 0,
  });

  return (
    <Dialog open={jobId != null} onClose={onClose} fullWidth maxWidth="md" aria-labelledby="job-preview-title">
      <DialogTitle id="job-preview-title">Chi tiết tin tuyển dụng</DialogTitle>
      <DialogContent dividers sx={{ overflowWrap: 'anywhere' }}>
        {isLoading ? <LoadingState label="Đang tải tin tuyển dụng…" /> : isError ? (
          <Alert severity="error" action={<Button color="inherit" onClick={() => refetch()}>Thử lại</Button>}>
            Không thể tải chi tiết tin tuyển dụng.
          </Alert>
        ) : job && (
          <Stack spacing={2.5}>
            <Box>
              <Typography variant="h6" fontWeight={700}>{job.title}</Typography>
              <Typography color="text.secondary">{job.companyName}</Typography>
            </Box>
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 1.5 }}>
              {[
                ['Địa điểm', job.location],
                ['Mức lương', formatSalaryRange(job.salaryMin, job.salaryMax, job.salaryCurrency)],
                ['Số lượng tuyển', job.vacancies],
                ['Hạn tuyển', job.expiresAt ? formatDate(job.expiresAt) : 'Chưa đặt'],
                ['Loại hình', getJobOptionLabel(EMPLOYMENT_TYPES, job.employmentType)],
                ['Hình thức làm việc', getJobOptionLabel(WORK_TYPES, job.workType)],
                ['Cấp bậc', getJobOptionLabel(EXPERIENCE_LEVELS, job.experienceLevel)],
                ['Lĩnh vực', job.categoryName],
                ['Kỹ năng', job.skills?.join(', ')],
              ].map(([label, value]) => value != null && value !== '' && (
                <Box key={label}>
                  <Typography variant="body2" color="text.secondary">{label}</Typography>
                  <Typography fontWeight={600}>{value}</Typography>
                </Box>
              ))}
            </Box>
            {[
              ['Mô tả công việc', job.description],
              ['Yêu cầu ứng viên', job.requirements],
              ['Quyền lợi', job.benefits],
            ].map(([label, content]) => content && (
              <Box key={label}>
                <Typography fontWeight={700} sx={{ mb: 1 }}>{label}</Typography>
                <FormattedText text={content} />
              </Box>
            ))}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Đóng</Button>
      </DialogActions>
    </Dialog>
  );
}

export default function JobApprovalPage() {
  const queryClient = useQueryClient();
  const [previewId, setPreviewId] = useState(null);
  const [rejectedJob, setRejectedJob] = useState(null);
  const [reason, setReason] = useState('');
  const { data, isLoading, isError } = useQuery({
    queryKey: ['employer-jobs'],
    queryFn: () => jobApi.listForEmployer({}),
  });

  const decide = useMutation({
    mutationFn: ({ id, targetStatus, note }) => jobApi.changeStatus(id, { targetStatus, note }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['employer-jobs'] }),
  });

  const reject = useMutation({
    mutationFn: ({ id, note }) => jobApi.changeStatus(id, { targetStatus: 'DRAFT', note }),
    onSuccess: () => {
      setRejectedJob(null);
      return queryClient.invalidateQueries({ queryKey: ['employer-jobs'] });
    },
  });

  const openRejectDialog = (job) => {
    reject.reset();
    setReason('');
    setRejectedJob(job);
  };

  const closeRejectDialog = () => {
    if (!reject.isPending) setRejectedJob(null);
  };

  const submitRejection = (event) => {
    event.preventDefault();
    const note = reason.trim();
    if (!rejectedJob || !note || reject.isPending) return;
    reject.mutate({ id: rejectedJob.id, note });
  };

  if (isLoading) return <LoadingState />;
  if (isError) return <ErrorState />;

  const pending = data.content.filter((j) => j.status === 'PENDING_APPROVAL');

  return (
    <Box>
      <PageHeader title="Duyệt tin tuyển dụng" />

      <SectionCard>
      <Table>
        <TableHead>
          <TableRow>
            <TableCell>Tiêu đề</TableCell>
            <TableCell>Địa điểm</TableCell>
            <TableCell>Trạng thái</TableCell>
            <TableCell align="right">Thao tác</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {pending.map((job) => (
            <TableRow key={job.id} hover onClick={() => setPreviewId(job.id)} sx={{ cursor: 'pointer' }}>
              <TableCell>
                <Button variant="text" color="inherit" sx={{ textTransform: 'none', textAlign: 'left', p: 0 }}
                  onClick={(event) => {
                    event.stopPropagation();
                    setPreviewId(job.id);
                  }}>
                  {job.title}
                </Button>
              </TableCell>
              <TableCell>{job.location}</TableCell>
              <TableCell><StatusChip status={job.status} /></TableCell>
              <TableCell align="right" sx={{ cursor: 'default' }} onClick={(event) => event.stopPropagation()}>
                <Stack direction="row" spacing={1} justifyContent="flex-end">
                  <Button size="small" variant="contained" color="success"
                    disabled={decide.isPending || reject.isPending}
                    onClick={() => decide.mutate({ id: job.id, targetStatus: 'PUBLISHED', note: 'Approved' })}>
                    Duyệt
                  </Button>
                  <Button size="small" variant="outlined" color="error"
                    disabled={decide.isPending || reject.isPending}
                    onClick={() => openRejectDialog(job)}>
                    Từ chối
                  </Button>
                </Stack>
              </TableCell>
            </TableRow>
          ))}
          {pending.length === 0 && (
            <TableRow>
              <TableCell colSpan={4} align="center">Không có tin nào đang chờ duyệt.</TableCell>
            </TableRow>
          )}
        </TableBody>
      </Table>
      </SectionCard>

      <JobPreview jobId={previewId} onClose={() => setPreviewId(null)} />

      <Dialog open={Boolean(rejectedJob)} onClose={closeRejectDialog} fullWidth maxWidth="sm"
        aria-labelledby="reject-job-title">
        <Box component="form" onSubmit={submitRejection}>
          <DialogTitle id="reject-job-title">Từ chối tin tuyển dụng</DialogTitle>
          <DialogContent>
            <Stack spacing={2} sx={{ pt: 1 }}>
              <Typography variant="body2">{rejectedJob?.title}</Typography>
              <TextField
                label="Lý do từ chối"
                required
                autoFocus
                fullWidth
                multiline
                minRows={3}
                inputProps={{ maxLength: 500 }}
                disabled={reject.isPending}
                value={reason}
                onChange={(event) => setReason(event.target.value)}
              />
              {reject.isError && (
                <Alert severity="error">Không thể gửi lý do từ chối. Vui lòng thử lại.</Alert>
              )}
            </Stack>
          </DialogContent>
          <DialogActions>
            <Button onClick={closeRejectDialog} disabled={reject.isPending}>Hủy</Button>
            <Button type="submit" variant="contained" color="error"
              disabled={!reason.trim() || reject.isPending}>
              {reject.isPending ? 'Đang gửi…' : 'Gửi'}
            </Button>
          </DialogActions>
        </Box>
      </Dialog>
    </Box>
  );
}
