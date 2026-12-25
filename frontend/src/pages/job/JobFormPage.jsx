import React, { useEffect, useMemo } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import { useForm, Controller } from 'react-hook-form';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Box, Grid, TextField, MenuItem, Button, Typography, Card, CardContent, Alert } from '@mui/material';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { jobApi } from '../../api/jobApi';
import { EMPLOYMENT_TYPES, EXPERIENCE_LEVELS, WORK_TYPES } from '../../utils/jobOptions';
import { formatMoney, formatMoneyInput, parseMoneyInput } from '../../utils/money';
import { dateTimeFormatError, formatDateTimeInput, parseDateTimeInput, vietnamDateTime } from '../../utils/dates';
import CalendarDateField from '../../components/common/CalendarDateField';

import { companyApi } from '../../api/companyApi';
import { useAuth } from '../../context/AuthContext';

function getSaveErrorMessage(error) {
  if (error?.status === 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
  if (error?.status === 403) return 'Bạn không có quyền lưu tin tuyển dụng này.';
  if (error?.status === 409 && error.message?.startsWith('Tin tuyển dụng trùng')) return error.message;
  if (error?.status === 409) return 'Trạng thái tin đã thay đổi. Vui lòng mở lại tin trước khi chỉnh sửa.';
  if (error?.status === 400) return 'Thông tin tin tuyển dụng không hợp lệ. Vui lòng kiểm tra lại các trường đã nhập.';
  if (!error?.status) return 'Không thể kết nối để lưu tin tuyển dụng. Vui lòng thử lại.';
  return 'Không thể lưu tin tuyển dụng lúc này. Vui lòng thử lại.';
}

export default function JobFormPage() {
  const { id } = useParams();
  const isEdit = Boolean(id);
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const { data: existingJob } = useQuery({
    queryKey: ['job', id],
    queryFn: () => jobApi.getEmployerById(id),
    enabled: isEdit,
  });

  const { tenantId } = useAuth();
  const { data: profile } = useQuery({
    queryKey: ['company-profile', tenantId],
    queryFn: companyApi.getProfile,
    enabled: !isEdit && Boolean(tenantId),
    retry: false,
  });
  const companyLocations = useMemo(() => [...new Set((profile?.locations || [])
    .filter(item => item.address?.trim() || item.city?.trim())
    .map(item => {
      const address = item.address?.trim() || '';
      const city = item.city?.trim() || '';
      const includeCity = city && !address.toLowerCase().endsWith(city.toLowerCase());
      return [address, includeCity && city].filter(Boolean).join(', ');
    }))], [profile?.locations]);

  const { control, handleSubmit, reset, getValues, getFieldState, setValue } = useForm({
    defaultValues: {
      title: '', description: '', requirements: '', benefits: '', location: '',
      salaryMin: '', salaryMax: '', salaryCurrency: 'VND',
      employmentType: 'FULL_TIME', experienceLevel: 'MID', workType: 'ONSITE',
      vacancies: 1, skills: '', tags: '', expiresAt: '',
    },
  });

  useEffect(() => {
    if (existingJob) {
      reset({
        ...existingJob,
        salaryMin: formatMoney(existingJob.salaryMin),
        salaryMax: formatMoney(existingJob.salaryMax),
        workType: existingJob.workType || 'ONSITE',
        expiresAt: formatDateTimeInput(existingJob.expiresAt),
        skills: (existingJob.skills || []).join(', '),
        tags: (existingJob.tags || []).join(', '),
      });
    }
  }, [existingJob, reset]);

  useEffect(() => {
    if (isEdit || getValues('location') || getFieldState('location').isTouched) return;
    const headquarters = (profile?.locations || []).find(item => item.headquarters);
    const address = headquarters
      ? [headquarters.address?.trim() || '', headquarters.city?.trim() &&
          !(headquarters.address || '').trim().toLowerCase().endsWith(headquarters.city.trim().toLowerCase())
          ? headquarters.city.trim() : ''].filter(Boolean).join(', ')
      : companyLocations[0];
    if (address) setValue('location', address, { shouldValidate: true });
  }, [profile, companyLocations, isEdit, getValues, getFieldState, setValue]);

  const saveMutation = useMutation({
    mutationFn: (payload) => (isEdit ? jobApi.update(id, payload) : jobApi.create(payload)),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['employer-jobs'] });
      queryClient.invalidateQueries({ queryKey: ['job-search'] });
      queryClient.invalidateQueries({ queryKey: ['job', id] });
      navigate('/employer/jobs');
    },
  });

  const onSubmit = (values) => {
    const payload = {
      ...values,
      salaryMin: parseMoneyInput(values.salaryMin),
      salaryMax: parseMoneyInput(values.salaryMax),
      vacancies: Number(values.vacancies),
      expiresAt: values.expiresAt.trim() ? `${parseDateTimeInput(values.expiresAt)}:00` : null,
      skills: values.skills ? values.skills.split(',').map((s) => s.trim()).filter(Boolean) : [],
      tags: values.tags ? values.tags.split(',').map((s) => s.trim()).filter(Boolean) : [],
    };
    saveMutation.mutate(payload);
  };

  return (
    <Box sx={{ width: '100%' }}>
      <Button
        component={RouterLink}
        to="/employer/jobs"
        color="primary"
        startIcon={<ArrowBackIcon />}
        sx={{ mb: 2 }}
      >
        Quay lại danh sách tin tuyển dụng
      </Button>

      <Card>
        <CardContent sx={{ p: { xs: 2, sm: 3 } }}>
          <Typography variant="h5" component="h1" sx={{ color: 'grey.800', mb: 2.5 }}>
            {isEdit ? 'Chỉnh sửa tin tuyển dụng' : 'Tạo tin tuyển dụng mới'}
          </Typography>

          <Box component="form" noValidate onSubmit={handleSubmit(onSubmit, () => saveMutation.reset())}>
            <Grid container spacing={2}>
              <Grid item xs={12}>
                <Controller name="title" control={control}
                  rules={{ validate: (value) => {
                    if (!value?.trim()) return 'Vui lòng nhập tiêu đề tin tuyển dụng.';
                    return value.length <= 255 || 'Tiêu đề tin tuyển dụng tối đa 255 ký tự.';
                  } }}
                  render={({ field, fieldState }) => (
                    <TextField {...field} fullWidth label="Tiêu đề tin tuyển dụng" required
                      error={!!fieldState.error} helperText={fieldState.error?.message} />
                  )} />
              </Grid>
              <Grid item xs={12} md={6}>
                <Controller name="expiresAt" control={control}
                  rules={{ validate: (value) => {
                    if (!value.trim()) return true;
                    const dateTime = parseDateTimeInput(value);
                    if (!dateTime) return dateTimeFormatError;
                    return vietnamDateTime(dateTime).getTime() > Date.now() || 'Hạn tuyển phải sau thời điểm hiện tại';
                  } }}
                  render={({ field, fieldState }) => (
                    <CalendarDateField name={field.name} value={field.value} onValueChange={field.onChange}
                      onBlur={field.onBlur} inputRef={field.ref} pickerType="datetime-local"
                      label={isEdit ? 'Hạn tuyển (có thể thay đổi)' : 'Hạn tuyển'}
                      error={!!fieldState.error}
                      helperText={fieldState.error?.message || 'Giờ Việt Nam. Để trống: tự đóng sau 30 ngày kể từ khi đăng tin'} />
                  )} />
              </Grid>
              <Grid item xs={12}>
                <Controller name="description" control={control}
                  rules={{ validate: (value) => Boolean(value?.trim()) || 'Vui lòng nhập mô tả công việc.' }}
                  render={({ field, fieldState }) => (
                    <TextField {...field} fullWidth multiline minRows={4} label="Mô tả công việc" required
                      error={!!fieldState.error} helperText={fieldState.error?.message} />
                  )} />
              </Grid>
              <Grid item xs={12}>
                <Controller name="requirements" control={control}
                  render={({ field }) => <TextField {...field} fullWidth multiline minRows={3} label="Yêu cầu" />} />
              </Grid>
              <Grid item xs={12}>
                <Controller name="benefits" control={control}
                  render={({ field }) => <TextField {...field} fullWidth multiline minRows={3} label="Quyền lợi" />} />
              </Grid>
              <Grid item xs={12} md={6}>
                <Controller name="location" control={control}
                  rules={{ validate: (value) => Boolean(value?.trim()) || 'Vui lòng nhập địa điểm làm việc.' }}
                  render={({ field, fieldState }) => (
                    companyLocations.length > 0 && !isEdit
                      ? <TextField {...field} select fullWidth label="Địa điểm" required
                          error={!!fieldState.error} helperText={fieldState.error?.message || 'Chọn địa điểm đã khai báo trong hồ sơ doanh nghiệp.'}>
                          {companyLocations.map(location => <MenuItem key={location} value={location}>{location}</MenuItem>)}
                        </TextField>
                      : <TextField {...field} fullWidth label="Địa điểm" required
                          error={!!fieldState.error} helperText={fieldState.error?.message} />
                  )} />
              </Grid>
              <Grid item xs={6} md={3}>
                <Controller name="salaryMin" control={control} rules={{
                  deps: ['salaryMax'],
                  validate: (value) => !value || Number.isFinite(parseMoneyInput(value)) || 'Vui lòng nhập lương tối thiểu hợp lệ.',
                }}
                  render={({ field, fieldState }) => (
                    <TextField {...field} fullWidth type="text" inputMode="decimal" label="Lương tối thiểu"
                      error={!!fieldState.error} helperText={fieldState.error?.message}
                      onChange={(event) => field.onChange(formatMoneyInput(event.target.value))} />
                  )} />
              </Grid>
              <Grid item xs={6} md={3}>
                <Controller name="salaryMax" control={control} rules={{
                  validate: (value, values) => {
                    if (!value) return true;
                    const max = parseMoneyInput(value);
                    if (!Number.isFinite(max)) return 'Vui lòng nhập lương tối đa hợp lệ.';
                    const min = parseMoneyInput(values.salaryMin);
                    return !(min > max) || 'Lương tối đa phải lớn hơn hoặc bằng lương tối thiểu.';
                  },
                }}
                  render={({ field, fieldState }) => (
                    <TextField {...field} fullWidth type="text" inputMode="decimal" label="Lương tối đa"
                      error={!!fieldState.error} helperText={fieldState.error?.message}
                      onChange={(event) => field.onChange(formatMoneyInput(event.target.value))} />
                  )} />
              </Grid>
              <Grid item xs={6} md={3}>
                <Controller name="employmentType" control={control}
                  render={({ field }) => (
                    <TextField {...field} select fullWidth label="Loại hình">
                      {EMPLOYMENT_TYPES.map(({ value, label }) => (
                        <MenuItem key={value} value={value}>{label}</MenuItem>
                      ))}
                    </TextField>
                  )} />
              </Grid>
              <Grid item xs={6} md={3}>
                <Controller name="experienceLevel" control={control}
                  render={({ field }) => (
                    <TextField {...field} select fullWidth label="Kinh nghiệm">
                      {EXPERIENCE_LEVELS.map(({ value, label }) => (
                        <MenuItem key={value} value={value}>{label}</MenuItem>
                      ))}
                    </TextField>
                  )} />
              </Grid>
              <Grid item xs={6} md={3}>
                <Controller name="vacancies" control={control} rules={{
                  required: 'Vui lòng nhập số lượng tuyển.',
                  validate: (value) => (Number.isInteger(Number(value)) && Number(value) >= 1)
                    || 'Số lượng tuyển phải là số nguyên từ 1 trở lên.',
                }}
                  render={({ field, fieldState }) => (
                    <TextField {...field} fullWidth type="number" label="Số lượng tuyển" required
                      inputProps={{ min: 1, step: 1 }}
                      error={!!fieldState.error} helperText={fieldState.error?.message} />
                  )} />
              </Grid>
              <Grid item xs={6} md={3}>
                <Controller name="workType" control={control}
                  render={({ field }) => (
                    <TextField {...field} select fullWidth label="Hình thức làm việc">
                      {WORK_TYPES.map((w) => <MenuItem key={w.value} value={w.value}>{w.label}</MenuItem>)}
                    </TextField>
                  )} />
              </Grid>
              <Grid item xs={12} md={6}>
                <Controller name="skills" control={control}
                  render={({ field }) => <TextField {...field} fullWidth label="Kỹ năng (cách nhau bởi dấu phẩy)" />} />
              </Grid>
              <Grid item xs={12} md={6}>
                <Controller name="tags" control={control}
                  render={({ field }) => <TextField {...field} fullWidth label="Tags (cách nhau bởi dấu phẩy)" />} />
              </Grid>
            </Grid>

            {saveMutation.isError && (
              <Alert severity="error" sx={{ mt: 2 }}>{getSaveErrorMessage(saveMutation.error)}</Alert>
            )}
            <Button type="submit" variant="contained" size="large" sx={{ mt: 3 }} disabled={saveMutation.isPending}>
              {isEdit ? 'Lưu thay đổi' : 'Tạo tin (Nháp)'}
            </Button>
          </Box>
        </CardContent>
      </Card>
    </Box>
  );
}
