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
  CircularProgress,
  MenuItem,
} from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useNavigate, useParams, useSearchParams, Link as RouterLink } from 'react-router-dom';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { offerApi } from '../../api/offerApi';
import { formatMoney, formatMoneyInput, parseMoneyInput } from '../../utils/money';
import { dateFormatError, formatDate, formatDateInput, parseDateInput } from '../../utils/dates';
import CalendarDateField from '../../components/common/CalendarDateField';
import EligibleApplicationPicker, { useEligibleApplications } from '../../components/ats/EligibleApplicationPicker';

function validateOffer(formData, draft) {
  const errors = {};
  const today = parseDateInput(formatDate(new Date()));
  const defaultExpiry = new Date(`${today}T00:00:00Z`);
  defaultExpiry.setUTCDate(defaultExpiry.getUTCDate() + 7);
  const salary = parseMoneyInput(formData.proposedSalary);
  const startDate = parseDateInput(formData.startDate);
  const enteredExpiry = parseDateInput(formData.expiryDate);
  const expiryDate = enteredExpiry || (draft ? draft.expiryDate : defaultExpiry.toISOString().slice(0, 10));

  if (salary === null) {
    errors.proposedSalary = 'Vui lòng nhập mức lương đề xuất.';
  } else if (!Number.isFinite(salary) || salary < 1) {
    errors.proposedSalary = 'Mức lương đề xuất phải từ 1 trở lên.';
  }

  if (!/^[A-Z]{3}$/.test(formData.currency)) {
    errors.currency = 'Vui lòng chọn loại tiền tệ hợp lệ.';
  }

  if (!formData.startDate.trim()) {
    errors.startDate = 'Vui lòng chọn ngày bắt đầu làm việc.';
  } else if (!startDate) {
    errors.startDate = dateFormatError;
  } else if (startDate <= today) {
    errors.startDate = 'Ngày bắt đầu làm việc phải sau ngày hôm nay.';
  }

  if (formData.expiryDate.trim() && !enteredExpiry) {
    errors.expiryDate = dateFormatError;
  } else if (enteredExpiry && enteredExpiry < today) {
    errors.expiryDate = 'Hạn phản hồi không được trước ngày hôm nay.';
  } else if (expiryDate && startDate && expiryDate > startDate) {
    errors.expiryDate = enteredExpiry
      ? 'Hạn phản hồi phải vào hoặc trước ngày bắt đầu làm việc.'
      : 'Vui lòng chọn hạn phản hồi vào hoặc trước ngày bắt đầu làm việc.';
  }

  if (formData.notes.length > 2000) {
    errors.notes = 'Ghi chú tối đa 2.000 ký tự.';
  }
  return errors;
}

export default function OfferCreatePage() {
  const { offerId } = useParams();
  const { data: draft, isPending, error } = useQuery({
    queryKey: ['offer-draft', offerId],
    queryFn: () => offerApi.getOfferById(offerId),
    enabled: Boolean(offerId),
    staleTime: 0,
  });

  if (offerId) {
    if (isPending) return <CircularProgress aria-label="Đang tải lời mời" />;
    if (error || draft?.status !== 'DRAFT') {
      return (
        <Alert severity="error">
          {error?.message || 'Chỉ có thể chỉnh sửa lời mời ở trạng thái Bản nháp.'}
          {' '}<RouterLink to="/employer/offers">Quay lại danh sách</RouterLink>
        </Alert>
      );
    }
  }

  return <OfferForm key={offerId || 'new'} draft={draft} />;
}

function OfferForm({ draft }) {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const [applicationId, setApplicationId] = useState(searchParams.get('applicationId') || '');
  const eligible = useEligibleApplications('offered', !draft);
  const application = eligible.data?.find((item) => item.id === applicationId);

  const [formData, setFormData] = useState({
    proposedSalary: formatMoney(draft?.proposedSalary),
    currency: draft?.currency ?? 'VND',
    startDate: formatDateInput(draft?.startDate),
    expiryDate: formatDateInput(draft?.expiryDate),
    notes: draft?.notes ?? '',
  });

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [submitted, setSubmitted] = useState(false);
  const errors = submitted ? validateOffer(formData, draft) : {};
  const currencyOptions = [...new Set(['VND', 'USD', 'EUR', formData.currency].filter(Boolean))];

  const handleChange = (e) => {
    const value = e.target.name === 'proposedSalary'
      ? formatMoneyInput(e.target.value)
      : e.target.value;
    setFormData({ ...formData, [e.target.name]: value });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (loading || (!draft && (!application || eligible.isError))) return;
    setSubmitted(true);
    setError(null);
    if (Object.keys(validateOffer(formData, draft)).length > 0) return;
    setLoading(true);
    try {
      const payload = {
        applicationId: draft?.applicationId ?? application?.id,
        candidateId: draft?.candidateId ?? application?.candidateId,
        proposedSalary: parseMoneyInput(formData.proposedSalary),
        currency: formData.currency,
        startDate: parseDateInput(formData.startDate),
        expiryDate: parseDateInput(formData.expiryDate),
        notes: formData.notes,
      };
      if (draft) {
        await offerApi.update(draft.id, payload);
      } else {
        await offerApi.createDraft(payload);
      }
      navigate('/employer/offers');
    } catch (err) {
      if (err.status === 401) {
        setError('Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.');
      } else if (err.status === 403) {
        setError('Hệ thống từ chối lưu lời mời. Vui lòng kiểm tra trạng thái hồ sơ và thử lại.');
      } else if (err.status === 409) {
        setError('Không thể lưu lời mời. Vui lòng kiểm tra xem hồ sơ đã có lời mời đang hiệu lực hay chưa.');
      } else {
        setError('Không thể lưu lời mời nhận việc. Vui lòng kiểm tra thông tin và thử lại.');
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <Container maxWidth={false} disableGutters>
      <Button
        component={RouterLink}
        to="/employer/offers"
        startIcon={<ArrowBackIcon />}
        sx={{ mb: 2 }}
      >
        Quay lại danh sách Offer
      </Button>

      <Paper elevation={2} sx={{ p: 4, borderRadius: 2 }}>
        <Typography variant="h5" fontWeight={700} gutterBottom>
          {draft ? 'Chỉnh sửa lời mời nhận việc' : 'Tạo bản nháp Thư mời nhận việc (Draft Offer)'}
        </Typography>

        {error && (
          <Alert severity="error" sx={{ mb: 3 }}>
            {error}
          </Alert>
        )}

        <Box component="form" noValidate onSubmit={handleSubmit}>
          <Stack spacing={2.5}>
            {!draft && (
              <EligibleApplicationPicker
                query={eligible}
                value={application}
                onChange={setApplicationId}
                stageLabel="Lời mời nhận việc"
                disabled={loading}
              />
            )}

            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField
                label="Mức lương đề xuất"
                name="proposedSalary"
                type="text"
                inputMode="decimal"
                required
                fullWidth
                value={formData.proposedSalary}
                onChange={handleChange}
                placeholder="25000000"
                error={Boolean(errors.proposedSalary)}
                helperText={errors.proposedSalary}
              />
              <TextField
                select
                label="Loại tiền tệ"
                name="currency"
                required
                sx={{ minWidth: 120 }}
                value={formData.currency}
                onChange={handleChange}
                error={Boolean(errors.currency)}
                helperText={errors.currency}
              >
                {currencyOptions.map((value) => <MenuItem key={value} value={value}>{value}</MenuItem>)}
              </TextField>
            </Stack>

            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <CalendarDateField
                label="Ngày bắt đầu làm việc"
                name="startDate"
                required
                value={formData.startDate}
                onValueChange={(startDate) => setFormData((current) => ({ ...current, startDate }))}
                error={Boolean(errors.startDate)}
                helperText={errors.startDate}
              />

              <CalendarDateField
                label="Hạn phản hồi lời mời"
                name="expiryDate"
                error={Boolean(errors.expiryDate)}
                helperText={errors.expiryDate || (draft
                  ? 'Để trống để giữ hạn hiện tại. Hạn phải vào hoặc trước ngày bắt đầu làm việc.'
                  : 'Mặc định 7 ngày kể từ lúc tạo nếu để trống. Phải vào hoặc trước ngày bắt đầu làm việc.')}
                value={formData.expiryDate}
                onValueChange={(expiryDate) => setFormData((current) => ({ ...current, expiryDate }))}
              />
            </Stack>

            <TextField
              label="Ghi chú / Quyền lợi đính kèm"
              name="notes"
              multiline
              rows={4}
              fullWidth
              value={formData.notes}
              onChange={handleChange}
              error={Boolean(errors.notes)}
              helperText={errors.notes}
              placeholder="Ví dụ: Thưởng hiệu suất hàng quý, bảo hiểm sức khỏe cao cấp..."
            />

            <Button
              type="submit"
              variant="contained"
              size="large"
              disabled={loading || (!draft && (!application || eligible.isError))}
              sx={{ mt: 2, py: 1.2, fontWeight: 700 }}
            >
              {loading ? 'Đang lưu...' : draft ? 'Lưu thay đổi' : 'Tạo bản nháp Offer'}
            </Button>
          </Stack>
        </Box>
      </Paper>
    </Container>
  );
}
