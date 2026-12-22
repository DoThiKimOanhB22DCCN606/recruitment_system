import React, { useState } from 'react';
import { formatDateTime } from '../../utils/dates';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Box, Button, Chip, CircularProgress, Dialog, DialogActions,
  DialogContent, DialogTitle, IconButton, Paper, Stack, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import EditIcon from '@mui/icons-material/Edit';
import BlockIcon from '@mui/icons-material/Block';
import CheckCircleOutlineIcon from '@mui/icons-material/CheckCircleOutline';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import { adminApi } from '../../api/adminApi';
import PageHeader from '../../components/common/PageHeader';

const emptyForm = { name: '', contactEmail: '', taxCode: '', status: 'ACTIVE' };
const rejectionReasonLimit = 1000;

export default function TenantManagementPage() {
  const queryClient = useQueryClient();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editingTenant, setEditingTenant] = useState(null);
  const [form, setForm] = useState(emptyForm);
  const [error, setError] = useState('');
  const [registrationMessage, setRegistrationMessage] = useState('');
  const [rejectingRegistration, setRejectingRegistration] = useState(null);
  const [rejectionReason, setRejectionReason] = useState('');
  const [rejectionError, setRejectionError] = useState('');

  const { data: tenants = [], isLoading, isError } = useQuery({
    queryKey: ['admin-tenants'],
    queryFn: adminApi.getTenants,
  });

  const { data: registrations = [], isError: registrationsError } = useQuery({
    queryKey: ['admin-company-registrations'],
    queryFn: adminApi.getCompanyRegistrations,
  });

  const registrationMutation = useMutation({
    mutationFn: ({ id, action, reason }) => action === 'approve'
      ? adminApi.approveCompanyRegistration(id)
      : adminApi.rejectCompanyRegistration(id, reason),
    onSuccess: (_result, variables) => {
      queryClient.invalidateQueries({ queryKey: ['admin-company-registrations'] });
      queryClient.invalidateQueries({ queryKey: ['admin-tenants'] });
      if (variables.action === 'reject') setRejectingRegistration(null);
      setRegistrationMessage(variables.action === 'approve' ? 'Đã duyệt và kích hoạt doanh nghiệp.' : 'Đã từ chối đăng ký doanh nghiệp.');
    },
    onError: (err, { action }) => {
      const message = err.message || 'Không thể xử lý đăng ký doanh nghiệp.';
      if (action === 'reject') setRejectionError(message);
      else setRegistrationMessage(message);
    },
  });

  const openRejection = (registration) => {
    setRejectionReason('');
    setRejectionError('');
    setRejectingRegistration(registration);
  };

  const closeRejection = () => {
    if (!registrationMutation.isPending) setRejectingRegistration(null);
  };

  const submitRejection = (event) => {
    event.preventDefault();
    const reason = rejectionReason.trim();
    if (!reason || registrationMutation.isPending) return;
    setRejectionError('');
    registrationMutation.mutate({ id: rejectingRegistration.id, action: 'reject', reason });
  };

  const saveMutation = useMutation({
    mutationFn: () => editingTenant
      ? adminApi.updateTenant(editingTenant.id, form)
      : adminApi.createTenant(form),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['admin-tenants'] });
      setDialogOpen(false);
      setError('');
    },
    onError: (err) => setError(err.message || 'Không thể lưu doanh nghiệp.'),
  });

  const actionMutation = useMutation({
    mutationFn: ({ action, tenant }) => {
      if (action === 'delete') return adminApi.deleteTenant(tenant.id);
      if (action === 'suspend') return adminApi.suspendTenant(tenant.id);
      return adminApi.activateTenant(tenant.id);
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin-tenants'] }),
    onError: (err) => setError(err.message || 'Thao tác thất bại. Vui lòng thử lại.'),
  });

  const openCreate = () => {
    setEditingTenant(null);
    setForm(emptyForm);
    setError('');
    setDialogOpen(true);
  };

  const openEdit = (tenant) => {
    setEditingTenant(tenant);
    setForm({ name: tenant.name || '', contactEmail: tenant.contactEmail || '', taxCode: tenant.taxCode || '', status: tenant.status || 'ACTIVE' });
    setError('');
    setDialogOpen(true);
  };

  const save = () => {
    if (!form.name.trim()) {
      setError('Vui lòng nhập tên doanh nghiệp.');
      return;
    }
    saveMutation.mutate();
  };

  const handleDelete = (tenant) => {
    if (window.confirm(`Xoá doanh nghiệp “${tenant.name}”? Không thể xoá nếu doanh nghiệp vẫn còn dữ liệu tuyển dụng.`)) {
      actionMutation.mutate({ action: 'delete', tenant });
    }
  };

  return (
    <Box sx={{ maxWidth: 1400 }}>
      <PageHeader
        title="Quản lý doanh nghiệp"
        subtitle="Thêm doanh nghiệp, cập nhật thông tin và trạng thái hoạt động."
        actions={<Button variant="contained" startIcon={<AddIcon />} onClick={openCreate}>Thêm doanh nghiệp</Button>}
      />

      {error && !dialogOpen && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
      {registrationMessage && <Alert severity="info" sx={{ mb: 2 }} onClose={() => setRegistrationMessage('')}>{registrationMessage}</Alert>}
      <Typography variant="h6" fontWeight={700} sx={{ mb: 1 }}>Doanh nghiệp chờ duyệt</Typography>
      {registrationsError && <Alert severity="error" sx={{ mb: 2 }}>Không tải được đăng ký doanh nghiệp.</Alert>}
      <TableContainer component={Paper} elevation={1} sx={{ mb: 4 }}>
        <Table size="small">
          <TableHead><TableRow>
            <TableCell>Doanh nghiệp</TableCell><TableCell>Người đăng ký</TableCell>
            <TableCell>Email liên hệ</TableCell><TableCell>Mã số thuế</TableCell>
            <TableCell>Ngày đăng ký</TableCell><TableCell align="right">Thao tác</TableCell>
          </TableRow></TableHead>
          <TableBody>
            {registrations.map((registration) => (
              <TableRow key={registration.id}>
                <TableCell>{registration.companyName}</TableCell>
                <TableCell>{registration.fullName}<br />{registration.email}</TableCell>
                <TableCell>{registration.contactEmail}</TableCell>
                <TableCell>{registration.taxCode}</TableCell>
                <TableCell>{registration.createdAt ? formatDateTime(registration.createdAt, true) : '—'}</TableCell>
                <TableCell align="right">
                  <Stack direction="row" justifyContent="flex-end" spacing={1}>
                    <Button size="small" variant="contained" disabled={registrationMutation.isPending}
                      onClick={() => registrationMutation.mutate({ id: registration.id, action: 'approve' })}>Duyệt</Button>
                    <Button size="small" color="error" disabled={registrationMutation.isPending}
                      onClick={() => openRejection(registration)}>Từ chối</Button>
                  </Stack>
                </TableCell>
              </TableRow>
            ))}
            {registrations.length === 0 && <TableRow><TableCell colSpan={6} align="center">Không có doanh nghiệp chờ duyệt.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
      <Typography variant="h6" fontWeight={700} sx={{ mb: 1 }}>Danh sách doanh nghiệp</Typography>
      {isError && <Alert severity="error" sx={{ mb: 2 }}>Không tải được danh sách doanh nghiệp. Vui lòng thử lại sau.</Alert>}
      {isLoading ? <Box sx={{ display: 'flex', justifyContent: 'center', p: 6 }}><CircularProgress /></Box> : (
        <TableContainer component={Paper} elevation={1}>
          <Table>
            <TableHead>
              <TableRow>
                <TableCell>Tên doanh nghiệp</TableCell>
                <TableCell>Email liên hệ</TableCell>
                <TableCell>Mã số thuế</TableCell>
                <TableCell>Mã doanh nghiệp</TableCell>
                <TableCell>Trạng thái</TableCell>
                <TableCell>Ngày tạo</TableCell>
                <TableCell align="right">Thao tác</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {tenants.map((tenant) => (
                <TableRow key={tenant.id} hover>
                  <TableCell sx={{ fontWeight: 600 }}>{tenant.name}</TableCell>
                  <TableCell>{tenant.contactEmail || '—'}</TableCell>
                  <TableCell>{tenant.taxCode || '—'}</TableCell>
                  <TableCell sx={{ fontFamily: 'monospace', wordBreak: 'break-all' }}>{tenant.id}</TableCell>
                  <TableCell><Chip size="small" label={tenant.status} color={tenant.status === 'ACTIVE' ? 'success' : 'default'} /></TableCell>
                  <TableCell>{tenant.createdAt ? formatDateTime(tenant.createdAt, true) : '—'}</TableCell>
                  <TableCell align="right">
                    <Tooltip title="Sửa"><IconButton aria-label="Sửa doanh nghiệp" onClick={() => openEdit(tenant)}><EditIcon /></IconButton></Tooltip>
                    {tenant.status === 'ACTIVE' ? (
                      <Tooltip title="Tạm ngưng"><IconButton aria-label="Tạm ngưng doanh nghiệp" color="warning" disabled={actionMutation.isPending} onClick={() => actionMutation.mutate({ action: 'suspend', tenant })}><BlockIcon /></IconButton></Tooltip>
                    ) : (
                      <Tooltip title="Kích hoạt"><IconButton aria-label="Kích hoạt doanh nghiệp" color="success" disabled={actionMutation.isPending} onClick={() => actionMutation.mutate({ action: 'activate', tenant })}><CheckCircleOutlineIcon /></IconButton></Tooltip>
                    )}
                    <Tooltip title="Xóa"><IconButton aria-label="Xoá doanh nghiệp" color="error" disabled={actionMutation.isPending} onClick={() => handleDelete(tenant)}><DeleteOutlineIcon /></IconButton></Tooltip>
                  </TableCell>
                </TableRow>
              ))}
              {tenants.length === 0 && <TableRow><TableCell colSpan={7} align="center">Chưa có doanh nghiệp nào.</TableCell></TableRow>}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <Dialog open={Boolean(rejectingRegistration)} onClose={closeRejection} fullWidth maxWidth="sm" aria-labelledby="registration-rejection-title">
        <DialogTitle id="registration-rejection-title">Từ chối đăng ký doanh nghiệp</DialogTitle>
        <DialogContent>
          <Stack component="form" id="registration-rejection-form" spacing={2} sx={{ pt: 1 }} onSubmit={submitRejection}>
            <Typography>Doanh nghiệp: <strong>{rejectingRegistration?.companyName}</strong></Typography>
            {rejectionError && <Alert severity="error">{rejectionError}</Alert>}
            <TextField
              autoFocus required fullWidth multiline minRows={3}
              label="Lý do từ chối"
              value={rejectionReason}
              disabled={registrationMutation.isPending}
              inputProps={{ maxLength: rejectionReasonLimit }}
              helperText={`Lý do sẽ được gửi cho người đăng ký (${rejectionReason.length}/${rejectionReasonLimit}).`}
              onChange={(event) => setRejectionReason(event.target.value)}
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={closeRejection} disabled={registrationMutation.isPending}>Hủy</Button>
          <Button type="submit" form="registration-rejection-form" variant="contained" color="error"
            disabled={!rejectionReason.trim() || registrationMutation.isPending}>
            {registrationMutation.isPending ? 'Đang gửi…' : 'Gửi'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={dialogOpen} onClose={() => !saveMutation.isPending && setDialogOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>{editingTenant ? 'Cập nhật doanh nghiệp' : 'Thêm doanh nghiệp'}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            {error && <Alert severity="error">{error}</Alert>}
            <TextField autoFocus required label="Tên doanh nghiệp" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
            <TextField label="Email liên hệ" type="email" value={form.contactEmail} onChange={(e) => setForm({ ...form, contactEmail: e.target.value })} />
            <TextField label="Mã số thuế" value={form.taxCode} onChange={(e) => setForm({ ...form, taxCode: e.target.value })} />
            {editingTenant && <TextField select SelectProps={{ native: true }} label="Trạng thái" value={form.status} onChange={(e) => setForm({ ...form, status: e.target.value })}>
              <option value="ACTIVE">ACTIVE</option><option value="SUSPENDED">SUSPENDED</option>
            </TextField>}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDialogOpen(false)} disabled={saveMutation.isPending}>Hủy</Button>
          <Button variant="contained" onClick={save} disabled={saveMutation.isPending}>{saveMutation.isPending ? 'Đang lưu…' : 'Lưu'}</Button>
        </DialogActions>
      </Dialog>

    </Box>
  );
}
