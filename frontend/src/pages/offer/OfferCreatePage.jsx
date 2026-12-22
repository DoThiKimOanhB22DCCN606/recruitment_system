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

const ACTIVE_OFFER_STATUSES = ['DRAFT', 'SENT', 'ACCEPTED'];
const OFFER_STATUS_NOTES = {
  DRAFT: 'Đã có bản nháp',
  SENT: 'Đã gửi thư mời',
  ACCEPTED: 'Đã chấp nhận',
};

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
  const eligibleAll = useEligibleApplications('offered', !draft);
  // The offer service allows only one draft/sent/accepted offer per application. Candidates that
  // already have one stay selectable, labelled, so the user can jump to that offer instead.
  const offers = useQuery({
    queryKey: ['offers'],
    queryFn: () => offerApi.getOffers(),
    enabled: !draft,
    staleTime: 0,
  });
  const offerList = Array.isArray(offers.data) ? offers.data : offers.data?.content || [];
  const activeOfferByApplication = new Map(offerList
    .filter((offer) => ACTIVE_OFFER_STATUSES.includes(offer.status))
    .map((offer) => [offer.applicationId, offer]));
  const eligible = { ...eligibleAll, isPending: eligibleAll.isPending || offers.isPending };
  const application = eligible.data?.find((item) => item.id === applicationId);
  const existingOffer = application ? activeOfferByApplication.get(application.id) : undefined;
  const optionNote = (item) => {
    const offer = activeOfferByApplication.get(item.id);
    return offer ? OFFER_STATUS_NOTES[offer.status] : '';
  };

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
    if (loading || (!draft && (!application || eligible.isError || existingOffer))) return;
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
        setError('Hồ sơ này đã có một lời mời nhận việc đang hiệu lực (bản nháp, đã gửi hoặc đã được chấp nhận). '
          + 'Mỗi hồ sơ chỉ có một lời mời hiệu lực — hãy xem hoặc chỉnh sửa lời mời đó trong danh sách thư mời.');
        offers.refetch();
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
        Quay lại danh sách thư mời
      </Button>

      <Paper elevation={2} sx={{ p: 4, borderRadius: 2 }}>
        <Typography variant="h5" fontWeight={700} gutterBottom>
          {draft ? 'Chỉnh sửa thư mời nhận việc' : 'Soạn thư mời nhận việc'}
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
                optionNote={optionNote}
                disabled={loading}
              />
            )}

            {!draft && existingOffer?.status === 'DRAFT' && (
              <Alert severity="info" action={
                <Button color="inherit" size="small" component={RouterLink}
                  to={`/employer/offers/${existingOffer.id}/edit`}>
                  Mở bản nháp
                </Button>
              }>
                Ứng viên này đã có bản nháp thư mời. Mỗi hồ sơ chỉ có một thư mời hiệu lực — hãy chỉnh sửa bản nháp đó.
              </Alert>
            )}
            {!draft && existingOffer && existingOffer.status !== 'DRAFT' && (
              <Alert severity="warning">
                {existingOffer.status === 'SENT'
                  ? 'Thư mời cho ứng viên này đã được gửi và đang chờ phản hồi, nên không thể tạo thư mời mới.'
                  : 'Ứng viên này đã chấp nhận thư mời, nên không thể tạo thư mời mới.'}
              </Alert>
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
              disabled={loading || (!draft && (!application || eligible.isError || Boolean(existingOffer)))}
              sx={{ mt: 2, py: 1.2, fontWeight: 700 }}
            >
              {loading ? 'Đang lưu...' : draft ? 'Lưu thay đổi' : 'Lưu bản nháp'}
            </Button>
          </Stack>
        </Box>
      </Paper>
    </Container>
  );
}
