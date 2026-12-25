import React, { useState } from 'react';
import {
  Alert, Box, Button, Chip, CircularProgress, Dialog, DialogActions,
  DialogContent, DialogTitle, IconButton, Paper, Stack, Table,
  TableBody, TableCell, TableContainer, TableHead, TableRow, TextField,
  Tooltip, Typography,
} from '@mui/material';
import GroupAddOutlinedIcon from '@mui/icons-material/GroupAddOutlined';
import PersonAddAltOutlinedIcon from '@mui/icons-material/PersonAddAltOutlined';
import EditOutlinedIcon from '@mui/icons-material/EditOutlined';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { authApi } from '../../api/authApi';
import { useAuth } from '../../context/AuthContext';

const ACCOUNT_STATUS = {
  ACTIVE: 'Đang hoạt động',
  LOCKED: 'Đã khoá',
  DEACTIVATED: 'Đã vô hiệu hoá',
  PENDING_APPROVAL: 'Chờ duyệt',
  REJECTED: 'Bị từ chối',
};

const emptyForm = { fullName: '', email: '', password: '', confirmPassword: '' };
const passwordPattern = /^(?=.*[A-Za-z])(?=.*\d)(?=.*[@$!%*#?&])[A-Za-z\d@$!%*#?&]{8,}$/;

export default function RecruiterInvitePage() {
  const { tenantId } = useAuth();
  const queryClient = useQueryClient();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [recruiterToDelete, setRecruiterToDelete] = useState(null);
  const [editingRecruiter, setEditingRecruiter] = useState(null);
  const [form, setForm] = useState(emptyForm);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');

  const { data: recruiters = [], isLoading, isError } = useQuery({
    queryKey: ['tenant-recruiters', tenantId],
    queryFn: authApi.getRecruiters,
    enabled: Boolean(tenantId),
  });

  const saveMutation = useMutation({
    mutationFn: () => editingRecruiter
      ? authApi.updateRecruiter(editingRecruiter.id, { fullName: form.fullName.trim(), email: form.email.trim(), password: form.password })
      : authApi.createRecruiter({ fullName: form.fullName.trim(), email: form.email.trim(), password: form.password }),
    onSuccess: (saved) => {
      queryClient.invalidateQueries({ queryKey: ['tenant-recruiters', tenantId] });
      setSuccess(editingRecruiter ? `Đã cập nhật tài khoản ${saved.email}.` : `Đã tạo tài khoản cho ${saved.email}.`);
      setDialogOpen(false);
      setEditingRecruiter(null);
      setForm(emptyForm);
      setError('');
    },
    onError: (err) => setError(err.message || 'Không thể lưu tài khoản chuyên viên tuyển dụng.'),
  });

  const deleteMutation = useMutation({
    mutationFn: authApi.deleteRecruiter,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['tenant-recruiters', tenantId] });
      setSuccess('Đã xoá tài khoản. Người này không còn đăng nhập được.');
    },
    onError: (err) => setError(err.message || 'Không thể xoá tài khoản chuyên viên tuyển dụng.'),
  });

  const openCreate = () => {
    setEditingRecruiter(null);
    setForm(emptyForm);
    setError('');
    setDialogOpen(true);
  };

  const openEdit = (recruiter) => {
    setEditingRecruiter(recruiter);
    setForm({ fullName: recruiter.fullName || '', email: recruiter.email || '', password: '', confirmPassword: '' });
    setError('');
    setDialogOpen(true);
  };

  const handleSave = (event) => {
    event.preventDefault();
    setError('');
    if (form.password !== form.confirmPassword) {
      setError('Hai mật khẩu không khớp.');
      return;
    }
    if ((!editingRecruiter || form.password) && !passwordPattern.test(form.password)) {
      setError('Mật khẩu cần ít nhất 8 ký tự, gồm chữ, số và ký tự đặc biệt (@$!%*#?&).');
      return;
    }
    saveMutation.mutate();
  };

  const handleDelete = (recruiter) => {
    setRecruiterToDelete(recruiter);
  };

  return (
    <Box sx={{ width: '100%', minWidth: 0 }}>
      <Paper elevation={2} sx={{ p: { xs: 2, sm: 3 }, borderRadius: 2 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ sm: 'center' }} spacing={2} sx={{ mb: 1 }}>
          <Stack direction="row" spacing={1.5} alignItems="center">
            <GroupAddOutlinedIcon color="primary" fontSize="large" />
            <Typography variant="h5" fontWeight={700}>Quản lý nhà tuyển dụng</Typography>
          </Stack>
          <Button variant="contained" sx={{ flexShrink: 0 }} startIcon={<PersonAddAltOutlinedIcon />} onClick={openCreate}>Thêm nhà tuyển dụng</Button>
        </Stack>
        <Typography color="text.secondary" sx={{ mb: 3 }}>
          Chuyên viên tuyển dụng của doanh nghiệp bạn. Tài khoản mới dùng được ngay sau khi tạo.
        </Typography>

        {success && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setSuccess('')}>{success}</Alert>}
        {error && !dialogOpen && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
        {isError && <Alert severity="error" sx={{ mb: 2 }}>Không tải được danh sách chuyên viên tuyển dụng.</Alert>}

        {isLoading ? <Box sx={{ display: 'flex', justifyContent: 'center', p: 5 }}><CircularProgress /></Box> : (
          <TableContainer component={Paper} variant="outlined">
            <Table sx={{
              minWidth: 620,
              '& tbody td:not([colspan]):nth-of-type(-n+2)': { overflowWrap: 'anywhere' },
              '& th:last-child, & td:last-child:not([colspan])': { width: 128, whiteSpace: 'nowrap' },
            }}>
              <TableHead><TableRow>
                <TableCell>Họ và tên</TableCell><TableCell>Email</TableCell>
                <TableCell>Trạng thái</TableCell><TableCell align="right">Thao tác</TableCell>
              </TableRow></TableHead>
              <TableBody>
                {recruiters.map((recruiter) => (
                  <TableRow key={recruiter.id} hover>
                    <TableCell>{recruiter.fullName || '—'}</TableCell>
                    <TableCell>{recruiter.email}</TableCell>
                    <TableCell><Chip size="small" label={ACCOUNT_STATUS[recruiter.status] || recruiter.status} color={recruiter.status === 'ACTIVE' ? 'success' : 'default'} /></TableCell>
                    <TableCell align="right">
                      <Tooltip title="Sửa"><IconButton aria-label={`Sửa ${recruiter.email}`} onClick={() => openEdit(recruiter)}><EditOutlinedIcon /></IconButton></Tooltip>
                      <Tooltip title="Xóa"><IconButton aria-label={`Xóa ${recruiter.email}`} color="error" disabled={deleteMutation.isPending || recruiter.status === 'DEACTIVATED'} onClick={() => handleDelete(recruiter)}><DeleteOutlineIcon /></IconButton></Tooltip>
                    </TableCell>
                  </TableRow>
                ))}
                {recruiters.length === 0 && <TableRow><TableCell colSpan={4} align="center">Doanh nghiệp chưa có chuyên viên tuyển dụng nào.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        )}

        <Alert severity="warning" sx={{ mt: 3 }}>Xoá một chuyên viên sẽ khoá tài khoản và đăng xuất họ khỏi mọi thiết bị.</Alert>
      </Paper>

      <Dialog open={dialogOpen} onClose={() => !saveMutation.isPending && setDialogOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>{editingRecruiter ? 'Sửa tài khoản chuyên viên' : 'Thêm nhà tuyển dụng'}</DialogTitle>
        <Box component="form" onSubmit={handleSave}>
          <DialogContent>
            <Stack spacing={2} sx={{ pt: 1 }}>
              {error && <Alert severity="error">{error}</Alert>}
              <TextField label="Họ và tên" required fullWidth value={form.fullName} onChange={(event) => setForm({ ...form, fullName: event.target.value })} />
              <TextField label="Email" type="email" autoComplete="email" required fullWidth value={form.email} onChange={(event) => setForm({ ...form, email: event.target.value })} />
              <TextField label={editingRecruiter ? 'Mật khẩu mới (để trống nếu không đổi)' : 'Mật khẩu ban đầu'} type="password" autoComplete="new-password" required={!editingRecruiter} fullWidth value={form.password} onChange={(event) => setForm({ ...form, password: event.target.value })} helperText="Tối thiểu 8 ký tự, gồm chữ, số và ký tự đặc biệt (@$!%*#?&)." />
              <TextField label="Nhập lại mật khẩu" type="password" autoComplete="new-password" required={Boolean(form.password)} fullWidth value={form.confirmPassword} onChange={(event) => setForm({ ...form, confirmPassword: event.target.value })} />
            </Stack>
          </DialogContent>
          <DialogActions sx={{ px: 3, pb: 2 }}>
            <Button onClick={() => setDialogOpen(false)} disabled={saveMutation.isPending}>Hủy</Button>
            <Button type="submit" variant="contained" disabled={saveMutation.isPending}>{saveMutation.isPending ? 'Đang lưu…' : editingRecruiter ? 'Lưu thay đổi' : 'Tạo tài khoản'}</Button>
          </DialogActions>
        </Box>
      </Dialog>

      <Dialog open={Boolean(recruiterToDelete)} onClose={() => !deleteMutation.isPending && setRecruiterToDelete(null)}>
        <DialogTitle>Xoá tài khoản chuyên viên tuyển dụng?</DialogTitle>
        <DialogContent>
          Tài khoản <strong>{recruiterToDelete?.fullName || recruiterToDelete?.email}</strong> sẽ bị vô hiệu hóa và các phiên đăng nhập sẽ bị thu hồi.
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setRecruiterToDelete(null)} disabled={deleteMutation.isPending}>Hủy</Button>
          <Button color="error" variant="contained" disabled={deleteMutation.isPending} onClick={() => {
            deleteMutation.mutate(recruiterToDelete.id, { onSuccess: () => setRecruiterToDelete(null) });
          }}>
            {deleteMutation.isPending ? 'Đang xóa…' : 'Xóa tài khoản'}
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
