import React, { useState, useEffect } from 'react';
import { dateFormatError, formatDate, formatDateInput, formatDateTime, parseDateInput } from '../../utils/dates';
import InterviewTimeSlots from '../../components/interview/InterviewTimeSlots';
import { interviewTypeLabels } from '../../utils/interviewOptions';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Container,
  Typography,
  Paper,
  Table,
  TableHead,
  TableRow,
  TableCell,
  TableBody,
  Button,
  Chip,
  Stack,
  Box,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  TextField,
  MenuItem,
  Rating,
  CircularProgress,
  Alert,
} from '@mui/material';
import { Link as RouterLink } from 'react-router-dom';
import AddIcon from '@mui/icons-material/Add';
import RateReviewIcon from '@mui/icons-material/RateReview';
import CancelIcon from '@mui/icons-material/Cancel';
import EditIcon from '@mui/icons-material/Edit';
import { interviewApi } from '../../api/interviewApi';
import { atsApi } from '../../api/atsApi';
import { jobApi } from '../../api/jobApi';
import { companyApi } from '../../api/companyApi';
import { useAuth } from '../../context/AuthContext';
import AppSnackbar from '../../components/common/AppSnackbar';

const recommendations = {
  PROCEED: 'Đạt yêu cầu - Đề xuất chuyển tiếp',
  OFFER: 'Đạt yêu cầu - Đề xuất gửi lời mời nhận việc',
  REJECT: 'Không đạt yêu cầu',
  SECOND_OPINION: 'Cần phỏng vấn thêm',
};

const emptySlot = { date: '', startTime: '08:00', endTime: '09:00' };
const minutesOf = (time) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
const timeOf = (minutes) => `${String(Math.floor(minutes / 60) % 24).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;

const interviewColumns = [
  { width: '17%' },
  { label: 'Vòng phỏng vấn', width: '12%' },
  { label: 'Thời gian', width: '17%' },
  { label: 'Thời lượng', width: '9%' },
  { label: 'Địa điểm / link', width: '15%' },
  { label: 'Trạng thái', width: '14%' },
  { label: 'Hành động', width: '16%' },
];

const interviewTableStyles = {
  tableLayout: 'fixed',
  '& .MuiTableCell-root': { px: { xs: 1, md: 1.25, xl: 2 }, overflowWrap: 'anywhere' },
  '& .MuiTableCell-head': { whiteSpace: 'normal' },
  '& .MuiChip-root': { maxWidth: '100%', height: 'auto', minHeight: 24 },
  '& .MuiChip-label': { whiteSpace: 'normal', py: 0.25 },
  '@media (max-width:899.95px)': {
    display: 'block',
    '& .MuiTableHead-root': { display: 'none' },
    '& .MuiTableBody-root': { display: 'block' },
    '& .MuiTableBody-root .MuiTableRow-root': {
      display: 'grid',
      gridTemplateColumns: 'minmax(0, 1fr) minmax(0, 1fr)',
      p: 1,
      borderBottom: 1,
      borderColor: 'divider',
      '&:last-child': { borderBottom: 0 },
    },
    '& .MuiTableBody-root .MuiTableCell-root': {
      display: 'block',
      textAlign: 'left',
      borderBottom: 0,
      py: 0.75,
      '&::before': {
        content: 'attr(data-label)',
        display: 'block',
        color: 'text.secondary',
        fontSize: '0.75rem',
        mb: 0.25,
      },
    },
    '& .MuiTableBody-root .MuiTableCell-root:first-of-type, & .MuiTableBody-root .MuiTableCell-root:last-of-type': {
      gridColumn: '1 / -1',
    },
  },
};

function canReply(item) {
  const future = (date, time) => date && time && Date.parse(`${date}T${time}+07:00`) > Date.now();
  if (item.status === 'SCHEDULED') return future(item.scheduledDate, item.startTime);
  return ['AWAITING_CANDIDATE_SELECTION', 'RESCHEDULE_REQUESTED'].includes(item.status)
    && item.timeSlots?.some(slot => future(slot.date, slot.startTime));
}

export default function InterviewListPage() {
  const { hasRole, user } = useAuth();
  const isEmployer = hasRole(['HR_ADMIN', 'RECRUITER']);
  const queryClient = useQueryClient();

  const [interviews, setInterviews] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [reply, setReply] = useState(null);
  const [sendingReply, setSendingReply] = useState(false);
  const [selectedSlots, setSelectedSlots] = useState({});
  const [toast, setToast] = useState({ open: false, severity: 'success', message: '' });
  const closeToast = () => setToast((current) => ({ ...current, open: false }));
  const showToast = (message, severity = 'success') => setToast({ open: true, severity, message });

  // Feedback dialog state
  const [openFeedback, setOpenFeedback] = useState(false);
  const [selectedInterview, setSelectedInterview] = useState(null);
  const [rating, setRating] = useState(4);
  const [feedbackNotes, setFeedbackNotes] = useState('');
  const [recommendation, setRecommendation] = useState('PROCEED');
  const [submittingFeedback, setSubmittingFeedback] = useState(false);
  const [viewingFeedback, setViewingFeedback] = useState(null);
  const [cancellingInterview, setCancellingInterview] = useState(null);
  const [cancelling, setCancelling] = useState(false);
  const feedbackQuery = useQuery({
    queryKey: ['interview-feedback', user?.userId, viewingFeedback?.id],
    queryFn: () => interviewApi.getFeedbacks(viewingFeedback.id),
    enabled: isEmployer && Boolean(viewingFeedback),
  });
  const [editingInterview, setEditingInterview] = useState(null);
  const [editForm, setEditForm] = useState(null);
  const [editError, setEditError] = useState('');
  const [savingInterview, setSavingInterview] = useState(false);

  const fetchInterviews = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = isEmployer
        ? await interviewApi.getInterviews()
        : await interviewApi.getMyInterviews();
      const items = Array.isArray(data) ? data : data?.content || [];
      if (isEmployer) {
        const enriched = await Promise.all(items.map(async (item) => {
          try {
            const response = await atsApi.getApplication(item.applicationId);
            const application = response?.data || response?.application || response;
            return {
              ...item,
              jobTitle: application?.jobTitle || item.jobTitle,
              candidateName: application?.candidateName
                || application?.candidateFullName
                || application?.candidate?.fullName
                || application?.fullName,
              candidateEmail: application?.candidateEmail
                || application?.candidate?.email,
            };
          } catch {
            return item;
          }
        }));
        setInterviews(enriched);
      } else {
        const applicationIds = [...new Set(items.map((item) => item.applicationId).filter(Boolean))];
        const applicationEntries = await Promise.all(applicationIds.map(async (applicationId) => {
          try {
            const response = await atsApi.getApplication(applicationId);
            return [applicationId, response?.data || response?.application || response];
          } catch {
            return [applicationId, null];
          }
        }));
        const applicationsById = new Map(applicationEntries);
        const jobIds = [...new Set(applicationEntries
          .map(([, application]) => application?.jobId)
          .filter(Boolean))];
        const jobEntries = await Promise.all(jobIds.map(async (jobId) => {
          try {
            return [jobId, await jobApi.getJobById(jobId)];
          } catch {
            return [jobId, null];
          }
        }));
        const jobsById = new Map(jobEntries);
        const tenantIds = [...new Set(applicationEntries
          .map(([, application]) => application?.tenantId)
          .filter(Boolean))];
        const brandEntries = await Promise.all(tenantIds.map(async (tenantId) => {
          try {
            return [tenantId, await companyApi.getBrandByTenant(tenantId)];
          } catch {
            return [tenantId, null];
          }
        }));
        const brandsByTenantId = new Map(brandEntries);
        setInterviews(items.map((item) => {
          const application = applicationsById.get(item.applicationId);
          const job = jobsById.get(application?.jobId);
          const brand = brandsByTenantId.get(application?.tenantId);
          return {
            ...item,
            jobTitle: job?.title || application?.jobTitle || item.jobTitle,
            companyName: brand?.name || job?.companyName || application?.companyName || item.companyName,
          };
        }));
      }
    } catch (err) {
      setError(err.message || 'Không thể tải danh sách phỏng vấn.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchInterviews();
  }, [isEmployer]);

  const handleOpenFeedback = (interview) => {
    setSelectedInterview(interview);
    setRating(4);
    setFeedbackNotes('');
    setRecommendation('PROCEED');
    setOpenFeedback(true);
  };

  const handleSubmitFeedback = async () => {
    if (!selectedInterview) return;
    setSubmittingFeedback(true);
    try {
      await interviewApi.submitFeedback(selectedInterview.id, {
        score: rating,
        feedback: feedbackNotes,
        recommendation,
      });
      setOpenFeedback(false);
      showToast('Đã lưu đánh giá phỏng vấn.');
      queryClient.invalidateQueries({ queryKey: ['interview-feedback', user?.userId, selectedInterview.id] });
      setViewingFeedback(selectedInterview);
      fetchInterviews();
    } catch (err) {
      showToast(err.message || 'Không thể gửi đánh giá phỏng vấn.', 'error');
    } finally {
      setSubmittingFeedback(false);
    }
  };

  const handleCancelInterview = async () => {
    if (!cancellingInterview || cancelling) return;
    setCancelling(true);
    try {
      await interviewApi.cancel(cancellingInterview.id);
      setCancellingInterview(null);
      showToast('Đã hủy lịch phỏng vấn.');
      fetchInterviews();
    } catch (err) {
      showToast(err.message || 'Không thể hủy phỏng vấn.', 'error');
    } finally {
      setCancelling(false);
    }
  };

  const openEditInterview = (item) => {
    setEditingInterview(item);
    setEditForm(null);
    setEditError('');
  };

  const closeEditInterview = () => {
    setEditingInterview(null);
    setEditForm(null);
    setEditError('');
  };

  const editingId = editingInterview?.id;
  const editDetails = useQuery({
    queryKey: ['interview-edit', editingId],
    queryFn: () => interviewApi.getInterviewById(editingId),
    enabled: Boolean(editingId),
    staleTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
  useEffect(() => {
    if (!editingId || editDetails.data?.id !== editingId || editDetails.isFetching) return;
    const item = editDetails.data;
    const awaitingSelection = ['AWAITING_CANDIDATE_SELECTION', 'RESCHEDULE_REQUESTED'].includes(item.status);
    const startTime = String(item.startTime || '').slice(0, 5);
    const legacyLink = /^https?:\/\//i.test(item.locationOrUrl || '');
    setEditForm({
      updatedAt: item.updatedAt,
      awaitingSelection,
      interviewType: item.interviewType || '',
      location: item.location ?? (legacyLink ? '' : item.locationOrUrl || ''),
      meetingUrl: item.meetingUrl ?? (legacyLink ? item.locationOrUrl : ''),
      interviewerEmails: (item.interviewerEmails || []).join(', '),
      slots: item.status === 'RESCHEDULE_REQUESTED' ? [{ ...emptySlot }] : awaitingSelection ? item.timeSlots.map((slot) => ({
        date: formatDateInput(slot.date), startTime: slot.startTime.slice(0, 5), endTime: slot.endTime.slice(0, 5),
      })) : [{ date: formatDateInput(item.scheduledDate), startTime,
        endTime: startTime ? timeOf(minutesOf(startTime) + item.durationMinutes) : '' }],
    });
  }, [editingId, editDetails.data, editDetails.isFetching]);

  const changeEditField = (name, value) => setEditForm((form) => ({ ...form, [name]: value }));

  const handleSaveInterview = async () => {
    if (!editingInterview || !editForm || savingInterview) return;
    setEditError('');
    const slots = editForm.slots.map((slot) => ({ ...slot, date: parseDateInput(slot.date) }));
    if (slots.some((slot) => !slot.date || !slot.startTime || !slot.endTime)) {
      setEditError(dateFormatError + ' Vui lòng điền đủ giờ bắt đầu và kết thúc.');
      return;
    }
    const firstSlot = slots[0];
    const duration = (minutesOf(firstSlot.endTime) - minutesOf(firstSlot.startTime) + 1440) % 1440;
    if (!editForm.awaitingSelection && (duration < 15 || duration > 480)) {
      setEditError('Thời lượng phỏng vấn phải từ 15 đến 480 phút.');
      return;
    }
    setSavingInterview(true);
    try {
      await interviewApi.update(editingInterview.id, {
        ...(editForm.awaitingSelection ? { timeSlots: slots } : {
          scheduledDate: firstSlot.date, startTime: firstSlot.startTime, durationMinutes: duration,
        }),
        interviewType: editForm.interviewType || null,
        location: editForm.location,
        meetingUrl: editForm.meetingUrl,
        ...(editForm.interviewerEmails !== (editDetails.data.interviewerEmails || []).join(', ') && {
          interviewerEmails: editForm.interviewerEmails.split(',').map((email) => email.trim()).filter(Boolean),
        }),
        updatedAt: editForm.updatedAt,
      });
      closeEditInterview();
      showToast('Đã cập nhật lịch phỏng vấn. Ứng viên đã được thông báo.');
      await fetchInterviews();
    } catch (err) {
      setEditError(err.message || 'Không thể cập nhật lịch phỏng vấn.');
    } finally {
      setSavingInterview(false);
    }
  };

  const submitReply = async () => {
    if (!reply || sendingReply || !reply.message.trim()) return;
    setSendingReply(true);
    try {
      const send = reply.decline ? interviewApi.decline : interviewApi.requestReschedule;
      await send(reply.item.id, { message: reply.message.trim(), updatedAt: reply.item.updatedAt });
      setSelectedSlots(current => ({ ...current, [reply.item.id]: '' }));
      showToast(reply.decline ? 'Bạn đã từ chối phỏng vấn.' : 'Đã gửi đề nghị đổi lịch cho nhà tuyển dụng.');
      setReply(null);
      fetchInterviews();
    } catch (err) {
      if (err.status === 409) {
        setReply(null);
        fetchInterviews();
        showToast('Lịch đã thay đổi hoặc đã quá giờ. Vui lòng kiểm tra lại.', 'error');
      } else {
        setReply(current => ({ ...current, error: err.message || 'Không thể gửi phản hồi. Vui lòng thử lại.' }));
      }
    } finally {
      setSendingReply(false);
    }
  };

  const handleSelectTimeSlot = async (interview) => {
    const slotIndex = selectedSlots[interview.id];
    if (slotIndex === undefined || slotIndex === '') return;
    try {
      await interviewApi.selectTimeSlot(interview.id, Number(slotIndex), interview.updatedAt);
      showToast('Bạn đã xác nhận khung giờ phỏng vấn.');
      fetchInterviews();
    } catch (err) {
      showToast(err.message || 'Không thể chọn khung giờ phỏng vấn.', 'error');
      if (err.status === 409) {
        setSelectedSlots((current) => ({ ...current, [interview.id]: '' }));
        fetchInterviews();
      }
    }
  };

  const getStatusChip = (status) => {
    switch (status) {
      case 'SCHEDULED':
        return <Chip label="Đã lên lịch" color="primary" size="small" />;
      case 'AWAITING_CANDIDATE_SELECTION':
        return <Chip label="Đang chờ" color="warning" size="small" />;
      case 'COMPLETED':
        return <Chip label="Đã hoàn thành" color="success" size="small" />;
      case 'RESCHEDULE_REQUESTED':
        return <Chip label="Đề nghị đổi lịch" color="warning" size="small" />;
      case 'DECLINED':
        return <Chip label="Ứng viên đã từ chối" color="error" size="small" />;
      case 'CANCELLED':
        return <Chip label="Đã hủy" color="error" size="small" />;
      default:
        return <Chip label={status} size="small" />;
    }
  };

  return (
    <Container maxWidth={false} disableGutters>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} sx={{ mb: 3 }}>
        <div>
          <Typography variant="h5" fontWeight={700}>
            {isEmployer ? 'Quản lý Lịch phỏng vấn' : 'Lịch phỏng vấn của tôi'}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {isEmployer ? 'Theo dõi và đánh giá các buổi phỏng vấn ứng viên' : 'Lịch phỏng vấn của bạn'}
          </Typography>
        </div>
        {isEmployer && (
          <Button
            component={RouterLink}
            to="/employer/interviews/schedule"
            variant="contained"
            startIcon={<AddIcon />}
          >
            Lên lịch phỏng vấn mới
          </Button>
        )}
      </Stack>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      ) : interviews.length === 0 ? (
        <Paper sx={{ p: 6, textAlign: 'center', borderRadius: 2 }}>
          <Typography color="text.secondary">Chưa có lịch phỏng vấn nào.</Typography>
        </Paper>
      ) : (
        <Paper elevation={2} sx={{ borderRadius: 2, overflow: 'hidden' }}>
          <Table size="small" sx={interviewTableStyles}>
            <TableHead>
              <TableRow>
                {interviewColumns.map(({ label, width }, index) => (
                  <TableCell key={label || 'participant'} sx={{ width, fontWeight: 700 }}
                    align={index === interviewColumns.length - 1 ? 'center' : 'left'}>
                    {label || (isEmployer ? 'Ứng viên / Vị trí' : 'Vị trí ứng tuyển / Công ty')}
                  </TableCell>
                ))}
              </TableRow>
            </TableHead>
            <TableBody>
              {interviews.map((item) => (
                <TableRow key={item.id} hover>
                  <TableCell data-label={isEmployer ? 'Ứng viên / Vị trí' : 'Vị trí ứng tuyển / Công ty'}>
                    <Typography variant="subtitle2" fontWeight={600}>
                      {isEmployer
                        ? (item.candidateName || item.candidateEmail || 'Chưa có tên ứng viên')
                        : (item.jobTitle || 'Vị trí ứng tuyển')}
                    </Typography>
                    <Typography variant="caption" color="text.secondary">
                      {isEmployer
                        ? (item.candidateName && item.candidateEmail ? item.candidateEmail : 'Hồ sơ ứng tuyển')
                        : (item.companyName || 'Chưa có thông tin công ty')}
                    </Typography>
                  </TableCell>
                  <TableCell data-label="Vòng phỏng vấn">
                    {interviewTypeLabels[item.interviewType] ?? 'Chưa xác định'}
                  </TableCell>
                  <TableCell data-label="Thời gian">
                    {item.status === 'AWAITING_CANDIDATE_SELECTION'
                      ? (
                        <Stack spacing={0.5}>
                          <Typography variant="caption" color="text.secondary">
                            {isEmployer ? 'Các khung giờ đã gửi' : 'Các khung giờ có thể chọn'}
                          </Typography>
                          {item.timeSlots?.map((slot, index) => (
                            <Typography key={`${slot.date}-${slot.startTime}-${index}`} variant="body2">
                              {formatDate(slot.date)}
                              {' · '}{String(slot.startTime).slice(0, 5)}–{String(slot.endTime).slice(0, 5)}
                            </Typography>
                          ))}
                        </Stack>
                      )
                      : (item.scheduledAt || (item.scheduledDate && item.startTime))
                      ? formatDateTime(item.scheduledAt || `${item.scheduledDate}T${item.startTime}`)
                      : 'Chưa đặt'}
                  </TableCell>
                  <TableCell data-label="Thời lượng">{item.status === 'AWAITING_CANDIDATE_SELECTION'
                    ? 'Theo khung giờ'
                    : `${item.durationMinutes || 60} phút`}</TableCell>
                  <TableCell data-label="Địa điểm / link">{item.location || item.locationOrUrl || 'Chưa có địa điểm'}</TableCell>
                  <TableCell data-label="Trạng thái">
                    {getStatusChip(item.status)}
                  </TableCell>
                  <TableCell data-label="Hành động" align="center">
                    <Stack direction="row" spacing={0.75} useFlexGap flexWrap="wrap"
                      justifyContent={{ xs: 'flex-start', md: 'center' }}
                      sx={{ '& .MuiButton-root': { whiteSpace: 'nowrap', minWidth: 0 } }}>
                      {!isEmployer && canReply(item) && (
                        <>
                          {item.status !== 'RESCHEDULE_REQUESTED' && (
                            <Button size="small" variant="outlined" onClick={() => setReply({ item, decline: false, message: '' })}>
                              Đề nghị đổi lịch
                            </Button>
                          )}
                          <Button size="small" color="error" variant="outlined"
                            onClick={() => setReply({ item, decline: true, message: '' })}>
                            Từ chối
                          </Button>
                        </>
                      )}
                      {item.status === 'SCHEDULED' && (item.meetingUrl || /^https?:\/\//i.test(item.locationOrUrl || '')) && (
                        <Button
                          size="small"
                          variant="outlined"
                          href={item.meetingUrl || item.locationOrUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                        >
                          Vào phòng họp
                        </Button>
                      )}
                      {isEmployer && ['SCHEDULED', 'AWAITING_CANDIDATE_SELECTION', 'RESCHEDULE_REQUESTED'].includes(item.status) && (
                          <Button size="small" variant="outlined" startIcon={<EditIcon />} onClick={() => openEditInterview(item)}>
                            {item.status === 'RESCHEDULE_REQUESTED' ? 'Gửi khung giờ mới' : 'Sửa'}
                          </Button>
                      )}
                      {isEmployer && item.status === 'SCHEDULED' && (
                        <>
                          <Button
                            size="small"
                            variant="contained"
                            color="success"
                            startIcon={<RateReviewIcon />}
                            onClick={() => handleOpenFeedback(item)}
                          >
                            Đánh giá
                          </Button>
                          <Button
                            size="small"
                            variant="outlined"
                            color="error"
                            startIcon={<CancelIcon />}
                            onClick={() => setCancellingInterview(item)}
                          >
                            Hủy
                          </Button>
                        </>
                      )}
                      {isEmployer && ['SCHEDULED', 'COMPLETED', 'CANCELLED'].includes(item.status) && (
                        <Button size="small" variant="outlined" onClick={() => setViewingFeedback(item)}>
                          Xem đánh giá
                        </Button>
                      )}
                      {!isEmployer && item.status === 'AWAITING_CANDIDATE_SELECTION' && (
                        <Stack spacing={1} alignItems={{ xs: 'flex-start', md: 'center' }} sx={{ width: '100%', minWidth: 0 }}>
                          <TextField
                            select
                            size="small"
                            fullWidth
                            label="Chọn khung giờ"
                            value={selectedSlots[item.id] ?? ''}
                            onChange={(event) => setSelectedSlots((current) => ({
                              ...current,
                              [item.id]: event.target.value,
                            }))}
                            sx={{ '& .MuiSelect-select': { whiteSpace: 'normal' } }}
                          >
                            {item.timeSlots?.map((slot, index) => (
                              <MenuItem key={`${slot.date}-${slot.startTime}-${index}`} value={index}>
                                {formatDate(slot.date)}
                                {' · '}{String(slot.startTime).slice(0, 5)}–{String(slot.endTime).slice(0, 5)}
                              </MenuItem>
                            ))}
                          </TextField>
                          <Button
                            size="small"
                            variant="contained"
                            disabled={selectedSlots[item.id] === undefined || selectedSlots[item.id] === ''}
                            onClick={() => handleSelectTimeSlot(item)}
                          >
                            Xác nhận
                          </Button>
                        </Stack>
                      )}
                    </Stack>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Paper>
      )}

      <Dialog open={Boolean(reply)} onClose={() => !sendingReply && setReply(null)} fullWidth maxWidth="sm">
        <DialogTitle>{reply?.decline ? 'Từ chối phỏng vấn' : 'Đề nghị đổi lịch phỏng vấn'}</DialogTitle>
        <DialogContent>
          <Typography sx={{ mb: 2 }}>
            {reply?.decline ? 'Bạn có chắc muốn từ chối buổi phỏng vấn này? Hồ sơ ứng tuyển vẫn được giữ lại.'
              : 'Bạn có thể tham gia vào thời gian nào? Người tạo lịch và người phỏng vấn sẽ nhận mô tả này trong thông báo.'}
          </Typography>
          <TextField fullWidth multiline minRows={3} required
            label={reply?.decline ? 'Lý do từ chối *' : 'Mô tả thời gian mong muốn *'}
            value={reply?.message || ''} disabled={sendingReply} inputProps={{ maxLength: 1000 }}
            helperText={`${reply?.message.length || 0}/1000 ký tự`}
            onChange={event => setReply({ ...reply, message: event.target.value, error: '' })} />
          {reply?.error && <Alert severity="error">{reply.error}</Alert>}
        </DialogContent>
        <DialogActions>
          <Button disabled={sendingReply} onClick={() => setReply(null)}>Hủy</Button>
          <Button variant="contained" color={reply?.decline ? 'error' : 'primary'}
            disabled={sendingReply || !reply || !reply.message.trim()} onClick={submitReply}>
            {sendingReply ? 'Đang gửi…' : reply?.decline ? 'Xác nhận từ chối' : 'Gửi đề nghị'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={Boolean(editingInterview)} onClose={() => !savingInterview && closeEditInterview()} maxWidth="md" fullWidth>
        <DialogTitle>Sửa lịch phỏng vấn</DialogTitle>
        <DialogContent>
          {editingInterview && (editDetails.isError ? (
            <Alert severity="error" action={<Button onClick={() => { setEditError(''); editDetails.refetch(); }}>Thử lại</Button>}>
              Không tải được thông tin lịch phỏng vấn.
            </Alert>
          ) : editForm ? (
            <Stack spacing={2} sx={{ mt: 1 }}>
              {editError && <Alert severity="error">{editError}</Alert>}
              <TextField
                label="Ứng viên"
                value={editingInterview.candidateName || editingInterview.candidateEmail || 'Chưa có thông tin ứng viên'}
                helperText={editingInterview.jobTitle}
                disabled
                fullWidth
                sx={{
                  '& .MuiInputLabel-root.Mui-disabled': { color: 'common.black' },
                  '& .MuiInputBase-input.Mui-disabled': { WebkitTextFillColor: 'text.secondary', color: 'text.secondary' },
                }}
              />
              <TextField select label="Vòng phỏng vấn" value={editForm.interviewType}
                onChange={(event) => changeEditField('interviewType', event.target.value)}>
                {!editForm.interviewType && <MenuItem value="">Chưa xác định</MenuItem>}
                {Object.entries(interviewTypeLabels).map(([value, label]) => <MenuItem key={value} value={value}>{label}</MenuItem>)}
              </TextField>
              <Typography fontWeight={600}>
                {editForm.awaitingSelection ? 'Các khung giờ ứng viên có thể chọn' : 'Khung giờ đã xác nhận'}
              </Typography>
              <InterviewTimeSlots slots={editForm.slots}
                onChange={(index, name, value) => setEditForm((form) => ({
                  ...form, slots: form.slots.map((slot, slotIndex) => slotIndex === index ? { ...slot, [name]: value } : slot),
                }))}
                onAdd={editForm.awaitingSelection ? () => setEditForm((form) => ({ ...form, slots: [...form.slots, emptySlot] })) : undefined}
                onRemove={editForm.awaitingSelection ? (index) => setEditForm((form) => ({
                  ...form, slots: form.slots.filter((_, slotIndex) => slotIndex !== index),
                })) : undefined} />
              {!editForm.awaitingSelection && <Typography variant="caption" color="text.secondary">
                Thời lượng được tính từ giờ bắt đầu đến giờ kết thúc.
              </Typography>}
              <TextField label="Đường dẫn phòng họp online (Google Meet / Zoom)" value={editForm.meetingUrl}
                onChange={(event) => changeEditField('meetingUrl', event.target.value)} />
              <TextField label="Email người phỏng vấn (phân cách bằng dấu phẩy)" value={editForm.interviewerEmails}
                onChange={(event) => changeEditField('interviewerEmails', event.target.value)} />
              <TextField label="Địa điểm / Ghi chú địa điểm" value={editForm.location}
                onChange={(event) => changeEditField('location', event.target.value)} />
              <Typography variant="caption" color="text.secondary">Sau khi lưu, ứng viên sẽ nhận được thông báo cập nhật lịch.</Typography>
            </Stack>
          ) : <CircularProgress size={24} aria-label="Đang tải lịch phỏng vấn" />)}
        </DialogContent>
        <DialogActions>
          <Button onClick={closeEditInterview} disabled={savingInterview}>Hủy</Button>
          <Button variant="contained" onClick={handleSaveInterview} disabled={savingInterview || !editForm || editDetails.isError}>
            {savingInterview ? 'Đang lưu…' : 'Lưu thay đổi'}
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog open={openFeedback} onClose={() => setOpenFeedback(false)} maxWidth="sm" fullWidth>
        <DialogTitle>Đánh giá phỏng vấn</DialogTitle>
        <DialogContent>
          <Stack spacing={2.5} sx={{ mt: 1 }}>
            <Box>
              <Typography variant="subtitle2" gutterBottom>
                Điểm đánh giá:
              </Typography>
              <Rating
                value={rating}
                onChange={(e, val) => setRating(val || 1)}
                max={5}
                size="large"
              />
            </Box>
            <TextField
              label="Kết luận khuyến nghị"
              select
              fullWidth
              value={recommendation}
              onChange={(e) => setRecommendation(e.target.value)}
            >
              {Object.entries(recommendations).map(([value, label]) => (
                <MenuItem key={value} value={value}>{label}</MenuItem>
              ))}
            </TextField>
            <TextField
              label="Nhận xét chi tiết"
              multiline
              rows={4}
              fullWidth
              required
              value={feedbackNotes}
              onChange={(e) => setFeedbackNotes(e.target.value)}
              placeholder="Nhập đánh giá về chuyên môn, thái độ, sự phù hợp văn hóa..."
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setOpenFeedback(false)} disabled={submittingFeedback}>
            Hủy
          </Button>
          <Button
            onClick={handleSubmitFeedback}
            variant="contained"
            disabled={submittingFeedback || !feedbackNotes}
          >
            {submittingFeedback ? 'Đang lưu...' : 'Lưu đánh giá'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog
        open={Boolean(cancellingInterview)}
        onClose={() => !cancelling && setCancellingInterview(null)}
        aria-labelledby="cancel-interview-title"
        fullWidth
        maxWidth="xs"
      >
        <DialogTitle id="cancel-interview-title">Xác nhận hủy lịch phỏng vấn</DialogTitle>
        <DialogContent>
          <Typography>
            Bạn có muốn hủy lịch phỏng vấn{cancellingInterview?.candidateName
              ? ` của ${cancellingInterview.candidateName}` : ''}? Ứng viên sẽ nhận được thông báo.
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setCancellingInterview(null)} disabled={cancelling}>Quay lại</Button>
          <Button color="error" variant="contained" onClick={handleCancelInterview} disabled={cancelling}>
            {cancelling ? 'Đang hủy…' : 'Xác nhận hủy'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog
        open={Boolean(viewingFeedback)}
        onClose={() => setViewingFeedback(null)}
        aria-labelledby="interview-feedback-title"
        fullWidth
        maxWidth="sm"
      >
        <DialogTitle id="interview-feedback-title">Đánh giá đã lưu</DialogTitle>
        <DialogContent dividers>
          {feedbackQuery.isPending ? (
            <CircularProgress size={24} aria-label="Đang tải đánh giá" />
          ) : feedbackQuery.isError ? (
            <Alert severity="error" action={<Button onClick={() => feedbackQuery.refetch()}>Thử lại</Button>}>
              Không thể tải danh sách đánh giá.
            </Alert>
          ) : feedbackQuery.data.length === 0 ? (
            <Typography color="text.secondary">Chưa có đánh giá cho lịch phỏng vấn này.</Typography>
          ) : (
            <Stack spacing={2}>
              {feedbackQuery.data.map((item) => (
                <Paper key={item.id} variant="outlined" sx={{ p: 2 }}>
                  <Typography fontWeight={700}>Điểm: {item.score}/5</Typography>
                  <Typography variant="body2" color="text.secondary">
                    {recommendations[item.recommendation] || item.recommendation}
                  </Typography>
                  <Typography sx={{ mt: 1, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
                    {item.feedback}
                  </Typography>
                </Paper>
              ))}
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setViewingFeedback(null)}>Đóng</Button>
        </DialogActions>
      </Dialog>

      <AppSnackbar
        open={toast.open}
        severity={toast.severity}
        message={toast.message}
        onClose={closeToast}
      />
    </Container>
  );
}
