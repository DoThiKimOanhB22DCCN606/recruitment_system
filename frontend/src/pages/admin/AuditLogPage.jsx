import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper,
  Stack, Table, TableBody, TableCell, TableContainer, TableHead, TablePagination, TableRow,
  TextField, Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import { adminApi } from '../../api/adminApi';
import PageHeader from '../../components/common/PageHeader';
import { dateTimeFormatError, formatDateTime, parseDateTimeInput, vietnamDateTime } from '../../utils/dates';
import CalendarDateField from '../../components/common/CalendarDateField';

const emptyFilters = { tenantName: '', actorName: '', entityName: '', actionType: '', from: '', to: '' };
const actions = {
  IAM: {
    COMPANY_REGISTRATION_APPROVED: 'Duyệt đăng ký doanh nghiệp',
    COMPANY_REGISTRATION_REJECTED: 'Từ chối đăng ký doanh nghiệp',
    INVITATION_SENT: 'Gửi lời mời tham gia',
    TENANT_CREATED: 'Tạo doanh nghiệp',
    TENANT_UPDATED: 'Cập nhật doanh nghiệp',
    TENANT_SUSPENDED: 'Tạm ngưng doanh nghiệp',
    TENANT_ACTIVATED: 'Kích hoạt doanh nghiệp',
    TENANT_DELETED: 'Xóa doanh nghiệp',
    USER_DEACTIVATED: 'Vô hiệu hóa tài khoản',
  },
  ATS: {
    APPLICATION_STAGE_CHANGED: 'Chuyển giai đoạn hồ sơ',
    APPLICATION_WITHDRAWN: 'Rút hồ sơ ứng tuyển',
  },
};
const entityTypes = { TENANT: 'Doanh nghiệp', USER: 'Tài khoản', INVITATION: 'Lời mời', APPLICATION: 'Hồ sơ ứng tuyển' };

function formatState(state) {
  if (!state) return '—';
  if (typeof state !== 'string') return JSON.stringify(state, null, 2);
  try {
    return JSON.stringify(JSON.parse(state), null, 2);
  } catch {
    return state;
  }
}

export default function AuditLogPage() {
  const [draft, setDraft] = useState(emptyFilters);
  const [filters, setFilters] = useState(emptyFilters);
  const [dateError, setDateError] = useState('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [source, setSource] = useState('IAM');
  const [selectedLog, setSelectedLog] = useState(null);
  const isAts = source === 'ATS';
  const activeFilters = Object.values(filters).filter(Boolean).length;
  const canClear = Object.values(draft).some(Boolean) || activeFilters > 0;

  const params = { page, size };
  for (const [key, value] of Object.entries(filters)) {
    if (value) params[key] = value;
  }

  const { data, isFetching, isError, refetch } = useQuery({
    queryKey: ['admin-audit-logs', source, params],
    queryFn: ({ signal }) => isAts ? adminApi.getAtsAuditLogs(params, signal) : adminApi.getAuditLogs(params, signal),
  });

  const updateDraft = (event) => {
    const { name, value } = event.target;
    setDraft((current) => ({ ...current, [name]: value }));
    if (name === 'from' || name === 'to') setDateError('');
  };

  const changeSource = (event) => {
    setSource(event.target.value);
    setDraft((current) => ({ ...current, entityName: '', actionType: '' }));
    setFilters((current) => ({ ...current, entityName: '', actionType: '' }));
    setPage(0);
  };

  const applyFilters = (event) => {
    event.preventDefault();
    const next = Object.fromEntries(Object.entries(draft).map(([key, value]) => [key, value.trim()]));
    const from = parseDateTimeInput(next.from);
    const to = parseDateTimeInput(next.to);
    if ((next.from && !from) || (next.to && !to)) {
      setDateError(dateTimeFormatError);
      return;
    }
    if (from && to && from > to) {
      setDateError('Thời điểm kết thúc phải bằng hoặc sau thời điểm bắt đầu.');
      return;
    }
    setDateError('');
    next.from = from ? vietnamDateTime(from).toISOString() : '';
    next.to = to ? vietnamDateTime(to).toISOString() : '';
    if (page === 0 && Object.entries(next).every(([key, value]) => filters[key] === value)) refetch();
    setPage(0);
    setFilters(next);
  };

  const clearFilters = () => {
    setDraft(emptyFilters);
    setFilters(emptyFilters);
    setDateError('');
    setPage(0);
  };

  const logs = data?.content ?? [];
  const total = data?.totalElements ?? 0;

  return (
    <Box sx={{ maxWidth: 1400 }}>
      <PageHeader title="Nhật ký hệ thống" subtitle="Tra cứu hoạt động quản trị và quy trình tuyển dụng." />

      <Paper component="form" aria-label="Tìm kiếm nhật ký" elevation={1} onSubmit={applyFilters} sx={{ p: 2, mb: 2 }}>
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, minmax(0, 1fr))', lg: 'repeat(4, minmax(0, 1fr))' }, gap: 2 }}>
          <TextField select label="Nguồn nhật ký" size="small" value={source} onChange={changeSource}>
            <MenuItem value="IAM">Tài khoản và hệ thống</MenuItem>
            <MenuItem value="ATS">Quy trình tuyển dụng</MenuItem>
          </TextField>
          <TextField label="Doanh nghiệp" name="tenantName" placeholder="Nhập tên doanh nghiệp" size="small" value={draft.tenantName} onChange={updateDraft} />
          <TextField label="Người thực hiện" name="actorName" placeholder="Nhập họ tên hoặc email" size="small" value={draft.actorName} onChange={updateDraft} />
          <TextField label={isAts ? 'Ứng viên' : 'Đối tượng'} name="entityName" placeholder={isAts ? 'Nhập họ tên hoặc email' : 'Nhập tên hoặc email'} size="small" value={draft.entityName} onChange={updateDraft} />
          <TextField select label="Hành động" name="actionType" size="small" value={draft.actionType} onChange={updateDraft}>
            <MenuItem value="">Tất cả hành động</MenuItem>
            {Object.entries(actions[source]).map(([value, label]) => <MenuItem key={value} value={value}>{label}</MenuItem>)}
          </TextField>
          <CalendarDateField label="Từ thời điểm" name="from" pickerType="datetime-local" size="small" value={draft.from}
            onValueChange={(value) => updateDraft({ target: { name: 'from', value } })} />
          <CalendarDateField label="Đến thời điểm" name="to" pickerType="datetime-local" size="small" value={draft.to}
            error={Boolean(dateError)} helperText={dateError}
            onValueChange={(value) => updateDraft({ target: { name: 'to', value } })} />
          <Stack direction="row" spacing={1} sx={{ alignItems: 'flex-start', flexWrap: 'wrap' }}>
            <Button type="submit" variant="contained" startIcon={<SearchIcon />}>Tìm kiếm</Button>
            <Button onClick={clearFilters} disabled={!canClear}>Xóa bộ lọc</Button>
          </Stack>
        </Box>
      </Paper>

      {isError && <Alert severity="error" sx={{ mb: 2 }} action={<Button color="inherit" onClick={() => refetch()}>Thử lại</Button>}>
        Không tải được nhật ký. Vui lòng thử lại.
      </Alert>}
      <TableContainer component={Paper} elevation={1} aria-busy={isFetching}>
        <Typography variant="body2" color="text.secondary" sx={{ px: 2, py: 1.5 }} aria-live="polite">
          {isFetching ? 'Đang tải nhật ký…' : !isError && `${total.toLocaleString('vi-VN')} bản ghi${activeFilters ? ' phù hợp' : ''}`}
        </Typography>
        <Table size="small" sx={{ minWidth: 680 }} aria-label="Kết quả nhật ký hệ thống">
          <TableHead><TableRow>
            <TableCell>Thời gian</TableCell><TableCell>Hành động</TableCell>
            <TableCell>{isAts ? 'Ứng viên' : 'Đối tượng'}</TableCell>
            <TableCell>Doanh nghiệp</TableCell><TableCell>Người thực hiện</TableCell>
            <TableCell align="right">Chi tiết</TableCell>
          </TableRow></TableHead>
          <TableBody>
            {logs.map((log) => (
              <TableRow key={log.id} hover>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDateTime(log.createdAt, true)}</TableCell>
                <TableCell>{actions[source][log.actionType] ?? log.actionType}</TableCell>
                <TableCell>
                  {log.entityName || (entityTypes[log.entityType] ?? log.entityType) || '—'}
                  {log.entityName && <Typography variant="caption" color="text.secondary" display="block">{entityTypes[log.entityType] ?? log.entityType}</Typography>}
                </TableCell>
                <TableCell>{log.tenantName || (log.tenantId ? 'Chưa rõ doanh nghiệp' : '—')}</TableCell>
                <TableCell>{log.actorName || (log.actorId ? 'Chưa rõ người thực hiện' : 'Hệ thống')}</TableCell>
                <TableCell align="right"><Button size="small" onClick={() => setSelectedLog(log)}>Xem</Button></TableCell>
              </TableRow>
            ))}
            {!isFetching && !isError && logs.length === 0 && <TableRow>
              <TableCell colSpan={6} align="center" sx={{ py: 4 }}>Không có bản ghi phù hợp.</TableCell>
            </TableRow>}
          </TableBody>
        </Table>
        <TablePagination
          component="div"
          count={isFetching && !data ? -1 : total}
          page={page}
          onPageChange={(_, nextPage) => setPage(nextPage)}
          rowsPerPage={size}
          onRowsPerPageChange={(event) => { setSize(Number(event.target.value)); setPage(0); }}
          rowsPerPageOptions={[10, 20, 50]}
          labelRowsPerPage="Số dòng mỗi trang"
        />
      </TableContainer>

      <Dialog open={Boolean(selectedLog)} onClose={() => setSelectedLog(null)} fullWidth maxWidth="sm" aria-labelledby="audit-detail-title">
        <DialogTitle id="audit-detail-title">Chi tiết nhật ký</DialogTitle>
        {selectedLog && <DialogContent dividers>
          <Stack spacing={1.5}>
            {[
              ['Hành động', actions[source][selectedLog.actionType] ?? selectedLog.actionType],
              ['Thời gian', formatDateTime(selectedLog.createdAt, true)],
              ['Mã đối tượng', selectedLog.entityId],
              ['Mã doanh nghiệp', selectedLog.tenantId],
              ['Mã người thực hiện', selectedLog.actorId],
              ['Địa chỉ IP', selectedLog.ipAddress],
            ].map(([label, value]) => <Typography key={label} variant="body2" sx={{ overflowWrap: 'anywhere' }}><strong>{label}</strong> · {value || '—'}</Typography>)}
            {[["Dữ liệu trước", selectedLog.beforeState], ["Dữ liệu sau", selectedLog.afterState]].map(([label, state]) => <Box key={label}>
              <Typography variant="subtitle2">{label}</Typography>
              <Box component="pre" sx={{ p: 1.5, m: 0, borderRadius: 1, bgcolor: 'action.hover', whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{formatState(state)}</Box>
            </Box>)}
          </Stack>
        </DialogContent>}
        <DialogActions><Button onClick={() => setSelectedLog(null)}>Đóng</Button></DialogActions>
      </Dialog>
    </Box>
  );
}
