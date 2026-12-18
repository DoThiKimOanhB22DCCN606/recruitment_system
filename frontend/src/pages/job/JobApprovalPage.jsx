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

/**
 * Admin view: lists jobs pending approval and lets the admin approve/reject.
 * In production this would call GET /jobs?status=PENDING_APPROVAL; here we
 * filter client-side over the general listing endpoint for simplicity.
 */
export default function JobApprovalPage() {
  const queryClient = useQueryClient();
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
            <TableRow key={job.id} hover>
              <TableCell>{job.title}</TableCell>
              <TableCell>{job.location}</TableCell>
              <TableCell><StatusChip status={job.status} /></TableCell>
              <TableCell align="right">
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
