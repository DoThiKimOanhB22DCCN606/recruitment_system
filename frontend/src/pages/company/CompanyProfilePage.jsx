import React, { useEffect, useRef, useState } from 'react';
import { useForm, Controller, useFieldArray } from 'react-hook-form';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Box, Card, CardContent, Typography, Grid, TextField, Button, Avatar,
  Stack, Divider, IconButton, Alert,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/Delete';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import { companyApi } from '../../api/companyApi';
import { useAuth } from '../../context/AuthContext';
import { LoadingState, ErrorState } from '../../components/common/LoadingState';

/**
 * Company profile page. Logo bytes are loaded through the authenticated API
 * because the MinIO container hostname is not available to the browser.
 */
export default function CompanyProfilePage() {
  const fileInputRef = useRef(null);
  const [logoObjectUrl, setLogoObjectUrl] = useState(null);
  const [logoError, setLogoError] = useState('');
  const queryClient = useQueryClient();
  const { tenantId } = useAuth();
  const profileQueryKey = ['company-profile', tenantId];

  const { data: profile, isLoading, isError } = useQuery({
    queryKey: profileQueryKey,
    queryFn: companyApi.getProfile,
    enabled: Boolean(tenantId),
  });

  const { control, handleSubmit, reset } = useForm({
    defaultValues: {
      name: '', description: '', industry: '', companySize: '', website: '',
      email: '', phone: '', locations: [], socialLinks: [],
    },
  });

  useEffect(() => {
    if (profile) reset(profile);
  }, [profile, reset]);

  useEffect(() => {
    if (!profile?.logoUrl) {
      setLogoObjectUrl(null);
      return undefined;
    }
    let active = true;
    let objectUrl;
    companyApi.getLogo().then((blob) => {
      objectUrl = URL.createObjectURL(blob);
      if (active) {
        setLogoObjectUrl(objectUrl);
        setLogoError('');
      } else {
        URL.revokeObjectURL(objectUrl);
      }
    }).catch((error) => {
      if (active) setLogoError(error.message || 'Không tải được logo doanh nghiệp.');
    });
    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [profile?.logoUrl]);

  const locations = useFieldArray({ control, name: 'locations' });
  const socialLinks = useFieldArray({ control, name: 'socialLinks' });

  const invalidate = (data) => {
    queryClient.setQueryData(profileQueryKey, data);
    queryClient.invalidateQueries({ queryKey: ['company-brand', tenantId] });
  };

  const saveMutation = useMutation({
    mutationFn: (payload) => companyApi.updateProfile(payload),
    onSuccess: invalidate,
  });

  const logoMutation = useMutation({
    mutationFn: (file) => companyApi.uploadLogo(file),
    onSuccess: (data) => {
      setLogoError('');
      invalidate(data);
    },
    onError: (error) => setLogoError(error.message || 'Không cập nhật được logo doanh nghiệp.'),
  });

  const handleLogoChange = (e) => {
    const file = e.target.files?.[0];
    if (file) {
      if (!['image/jpeg', 'image/png'].includes(file.type)) {
        setLogoError('Chỉ hỗ trợ ảnh JPG hoặc PNG.');
      } else if (file.size > 2_097_152) {
        setLogoError('Logo phải nhỏ hơn hoặc bằng 2 MB.');
      } else {
        setLogoError('');
        logoMutation.mutate(file);
      }
    }
    e.target.value = '';
  };

  if (isLoading) return <LoadingState />;
  if (isError) return <ErrorState />;

  return (
    <Card sx={{ width: '100%', minWidth: 0 }}>
      <CardContent sx={{ p: { xs: 2, sm: 3 } }}>
        <Stack direction="row" spacing={{ xs: 1.5, sm: 3 }} alignItems="center" sx={{ mb: 3 }}>
          <Avatar src={logoObjectUrl || undefined} sx={{ width: 80, height: 80 }} variant="rounded" />
          <Box sx={{ minWidth: 0, overflowWrap: 'anywhere' }}>
            <Typography variant="h5" fontWeight={700}>{profile.name || 'Hồ sơ doanh nghiệp'}</Typography>
            <Button size="small" startIcon={<UploadFileIcon />} disabled={logoMutation.isPending}
              onClick={() => fileInputRef.current.click()} sx={{ mt: 1 }}>
              {logoMutation.isPending ? 'Đang tải logo...' : 'Cập nhật logo'}
            </Button>
            <input ref={fileInputRef} type="file" accept="image/jpeg,image/png" hidden onChange={handleLogoChange} />
          </Box>
        </Stack>
        {logoError && <Alert severity="error" sx={{ mb: 2 }}>{logoError}</Alert>}

        <Box component="form" onSubmit={handleSubmit((v) => saveMutation.mutate(v))}>
          <Grid container spacing={2}>
            <Grid item xs={12} md={6}>
              <Controller name="name" control={control} render={({ field }) =>
                <TextField {...field} fullWidth label="Tên công ty" required />} />
            </Grid>
            <Grid item xs={12} md={6}>
              <Controller name="industry" control={control} render={({ field }) =>
                <TextField {...field} fullWidth label="Lĩnh vực hoạt động" />} />
            </Grid>
            <Grid item xs={12} md={4}>
              <Controller name="companySize" control={control} render={({ field }) =>
                <TextField {...field} fullWidth label="Quy mô công ty" />} />
            </Grid>
            <Grid item xs={12} md={4}>
              <Controller name="website" control={control} render={({ field }) =>
                <TextField {...field} fullWidth label="Website" />} />
            </Grid>
            <Grid item xs={12} md={4}>
              <Controller name="email" control={control} render={({ field }) =>
                <TextField {...field} fullWidth label="Email liên hệ" />} />
            </Grid>
            <Grid item xs={12}>
              <Controller name="description" control={control} render={({ field }) =>
                <TextField {...field} fullWidth multiline minRows={4} label="Mô tả doanh nghiệp" />} />
            </Grid>
          </Grid>

          <Divider sx={{ my: 3 }} />
          <SectionHeader title="Địa chỉ" onAdd={() => locations.append({ address: '', city: '', country: 'Vietnam' })} />
          {locations.fields.map((f, idx) => (
            <Grid container spacing={2} key={f.id} sx={{ mb: 2 }} alignItems="center">
              <Grid item xs={12} md={6}>
                <Controller name={`locations.${idx}.address`} control={control}
                  render={({ field }) => <TextField {...field} fullWidth label="Địa chỉ" size="small" />} />
              </Grid>
              <Grid item xs={10} md={5}>
                <Controller name={`locations.${idx}.city`} control={control}
                  render={({ field }) => <TextField {...field} fullWidth label="Thành phố" size="small" />} />
              </Grid>
              <Grid item xs={2} md={1} sx={{ textAlign: 'right' }}>
                <IconButton onClick={() => locations.remove(idx)}><DeleteIcon fontSize="small" /></IconButton>
              </Grid>
            </Grid>
          ))}

          <Divider sx={{ my: 3 }} />
          <SectionHeader title="Mạng xã hội" onAdd={() => socialLinks.append({ platform: '', url: '' })} />
          {socialLinks.fields.map((f, idx) => (
            <Grid container spacing={2} key={f.id} sx={{ mb: 2 }} alignItems="center">
              <Grid item xs={12} md={4}>
                <Controller name={`socialLinks.${idx}.platform`} control={control}
                  render={({ field }) => <TextField {...field} fullWidth label="Nền tảng" size="small" />} />
              </Grid>
              <Grid item xs={10} md={7}>
                <Controller name={`socialLinks.${idx}.url`} control={control}
                  render={({ field }) => <TextField {...field} fullWidth label="URL" size="small" />} />
              </Grid>
              <Grid item xs={2} md={1} sx={{ textAlign: 'right' }}>
                <IconButton onClick={() => socialLinks.remove(idx)}><DeleteIcon fontSize="small" /></IconButton>
              </Grid>
            </Grid>
          ))}

          <Button type="submit" variant="contained" size="large" sx={{ mt: 3, width: { xs: '100%', sm: 'auto' } }}>
            Lưu hồ sơ doanh nghiệp
          </Button>
        </Box>
      </CardContent>
    </Card>
  );
}

function SectionHeader({ title, onAdd }) {
  return (
    <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
      <Typography variant="h6">{title}</Typography>
      <IconButton color="primary" onClick={onAdd}><AddIcon /></IconButton>
    </Stack>
  );
}
