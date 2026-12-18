import React, { useState } from 'react';
import {
  Container,
  Paper,
  Typography,
  TextField,
  Button,
  Box,
  Stack,
  Alert,
  MenuItem,
} from '@mui/material';
import { useNavigate, useSearchParams, Link as RouterLink } from 'react-router-dom';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { interviewApi } from '../../api/interviewApi';
import { dateFormatError, parseDateInput, vietnamDateTime } from '../../utils/dates';
import InterviewTimeSlots from '../../components/interview/InterviewTimeSlots';
import { interviewTypeLabels } from '../../utils/interviewOptions';
import EligibleApplicationPicker, { useEligibleApplications } from '../../components/ats/EligibleApplicationPicker';

export default function InterviewSchedulePage() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();

  const [applicationId, setApplicationId] = useState(searchParams.get('applicationId') || '');
  const eligible = useEligibleApplications('interviewing');
  const application = eligible.data?.find((item) => item.id === applicationId);

  const [formData, setFormData] = useState({
    interviewType: 'TECHNICAL',
    meetingUrl: '',
    interviewerEmails: '',
    location: 'Google Meet / Online',
  });
  const [timeSlots, setTimeSlots] = useState([{ date: '', startTime: '08:00', endTime: '10:00' }]);

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const handleChange = (e) => {
    setFormData({ ...formData, [e.target.name]: e.target.value });
  };

  const handleSlotChange = (index, field, value) => {
    setTimeSlots((current) => current.map((slot, slotIndex) => (
      slotIndex === index ? { ...slot, [field]: value } : slot
    )));
  };

  const addTimeSlot = () => {
    setTimeSlots((current) => [...current, { date: '', startTime: '14:00', endTime: '16:00' }]);
  };

  const removeTimeSlot = (index) => {
    setTimeSlots((current) => current.filter((_, slotIndex) => slotIndex !== index));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!application || eligible.isError) return;
    setLoading(true);
    setError(null);
    try {
      if (timeSlots.length === 0) {
        throw new Error('Hãy thêm ít nhất một khung giờ để ứng viên lựa chọn.');
      }
      const slots = timeSlots.map((slot) => {
        if (!slot.date.trim() || !slot.startTime || !slot.endTime) {
          throw new Error('Hãy điền ngày, giờ bắt đầu và giờ kết thúc cho từng khung giờ.');
        }
        const date = parseDateInput(slot.date);
        if (!date) throw new Error(dateFormatError);
        if (slot.endTime <= slot.startTime) {
          throw new Error('Giờ kết thúc phải sau giờ bắt đầu trong mỗi khung.');
        }
        if (vietnamDateTime(`${date}T${slot.startTime}`).getTime() <= Date.now()) {
          throw new Error('Các khung giờ phải nằm trong tương lai.');
        }
        return { ...slot, date };
      });
      await interviewApi.schedule({
        applicationId: application.id,
        interviewType: formData.interviewType,
        durationMinutes: 60,
        timeSlots: slots,
        meetingUrl: formData.meetingUrl,
        interviewerEmails: formData.interviewerEmails ? formData.interviewerEmails.split(',').map(s => s.trim()) : [],
        location: formData.location,
      });
      navigate('/employer/interviews');
    } catch (err) {
      setError(err.message || 'Không thể lên lịch phỏng vấn.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <Container maxWidth={false} disableGutters>
      <Button
        component={RouterLink}
        to="/employer/interviews"
        startIcon={<ArrowBackIcon />}
        sx={{ mb: 2 }}
      >
        Quay lại danh sách phỏng vấn
      </Button>

      <Paper elevation={2} sx={{ p: 4, borderRadius: 2 }}>
        <Typography variant="h5" fontWeight={700} gutterBottom>
          Lên lịch phỏng vấn ứng viên
        </Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 3 }}>
          Thêm một hoặc nhiều khung giờ. Ứng viên sẽ chọn một khung; thời lượng buổi phỏng vấn bằng khoảng thời gian đã chọn.
        </Typography>

        {error && (
          <Alert severity="error" sx={{ mb: 3 }}>
            {error}
          </Alert>
        )}

        <Box component="form" onSubmit={handleSubmit}>
          <Stack spacing={2.5}>
            <EligibleApplicationPicker
              query={eligible}
              value={application}
              onChange={setApplicationId}
              stageLabel="Phỏng vấn"
              disabled={loading}
            />

            <TextField
              select
              label="Vòng phỏng vấn"
              name="interviewType"
              required
              fullWidth
              value={formData.interviewType}
              onChange={handleChange}
            >
              {Object.entries(interviewTypeLabels).map(([value, label]) => <MenuItem key={value} value={value}>{label}</MenuItem>)}
            </TextField>

            <Box>
              <Typography variant="subtitle1" fontWeight={700} gutterBottom>
                Các khung giờ ứng viên có thể chọn
              </Typography>
              <InterviewTimeSlots slots={timeSlots} onChange={handleSlotChange} onAdd={addTimeSlot} onRemove={removeTimeSlot} />
            </Box>

            <TextField
              label="Đường dẫn phòng họp online (Google Meet / Zoom)"
              name="meetingUrl"
              placeholder="https://meet.google.com/xyz-abcd-efg"
              fullWidth
              value={formData.meetingUrl}
              onChange={handleChange}
            />

            <TextField
              label="Email người phỏng vấn (phân cách bằng dấu phẩy)"
              name="interviewerEmails"
              placeholder="interviewer1@company.com, techlead@company.com"
              fullWidth
              value={formData.interviewerEmails}
              onChange={handleChange}
            />

            <TextField
              label="Địa điểm / Ghi chú địa điểm"
              name="location"
              fullWidth
              value={formData.location}
              onChange={handleChange}
            />

            <Button
              type="submit"
              variant="contained"
              size="large"
              disabled={loading || !application || eligible.isError}
              sx={{ mt: 2, py: 1.2, fontWeight: 700 }}
            >
              {loading ? 'Đang tạo lịch...' : 'Xác nhận tạo lịch phỏng vấn'}
            </Button>
          </Stack>
        </Box>
      </Paper>
    </Container>
  );
}
