import React, { useState, useEffect } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  Typography,
  TextField,
  RadioGroup,
  FormControlLabel,
  Radio,
  Box,
  Alert,
  CircularProgress,
  Stack,
  Divider,
} from '@mui/material';
import CloudUploadIcon from '@mui/icons-material/CloudUpload';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import { candidateApi } from '../../api/candidateApi';
import { atsApi } from '../../api/atsApi';
import { CV_FILE_ACCEPT, CV_FILE_HINT, getCvUploadError, validateCvFile } from '../../utils/cvUpload';

export default function ApplyModal({ open, onClose, job, onSuccess, onAlreadyApplied, alreadyApplied = false }) {
  const [cvs, setCvs] = useState([]);
  const [selectedCvId, setSelectedCvId] = useState('');
  const [coverLetter, setCoverLetter] = useState('');
  const [loadingCvs, setLoadingCvs] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState(null);
  const [success, setSuccess] = useState(false);

  useEffect(() => {
    if (open) {
      loadCvs();
      setSuccess(false);
      setError(null);
    }
  }, [open]);

  const loadCvs = async () => {
    setLoadingCvs(true);
    setError(null);
    try {
      const res = await candidateApi.getCvs();
      const list = Array.isArray(res) ? res : res?.content || [];
      setCvs(list);
      if (list.length > 0) {
        const def = list.find((c) => c.isDefault) || list[0];
        setSelectedCvId(String(def.id));
      } else {
        setSelectedCvId('');
      }
    } catch (err) {
      setError('Không thể tải danh sách CV. Vui lòng thử lại.');
    } finally {
      setLoadingCvs(false);
    }
  };

  const handleFileUpload = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    const validationError = validateCvFile(file);
    if (validationError) {
      setError(validationError);
      return;
    }

    setUploading(true);
    setError(null);
    try {
      const newCv = await candidateApi.uploadCv(file, true);
      await loadCvs();
      if (newCv?.id) {
        setSelectedCvId(String(newCv.id));
      }
    } catch (err) {
      setError(getCvUploadError(err));
    } finally {
      setUploading(false);
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (alreadyApplied) return;
    if (!selectedCvId) {
      setError('Vui lòng chọn hoặc tải lên một CV để ứng tuyển.');
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const jobId = Number(job?.id);
      const cvId = Number(selectedCvId);
      if (!Number.isSafeInteger(jobId) || jobId <= 0 || !Number.isSafeInteger(cvId) || cvId <= 0) {
        throw new Error('ID công việc hoặc CV không hợp lệ. Vui lòng tải lại trang và thử lại.');
      }
      const idempotencyKey =
        typeof crypto !== 'undefined' && crypto.randomUUID
          ? crypto.randomUUID()
          : '50000000-0000-4000-8000-' + Date.now().toString(16).padStart(12, '0');

      await atsApi.apply(
        {
          jobId,
          cvId,
          coverLetter: coverLetter.trim() || undefined,
        },
        idempotencyKey
      );

      setSuccess(true);
      if (onSuccess) {
        onSuccess();
      }
    } catch (err) {
      const msg = err.message || '';
      if (msg.includes('ERR_DUPLICATE_APPLICATION') || msg.includes('already applied')) {
        setError('Bạn đã nộp hồ sơ ứng tuyển vào vị trí này trước đó.');
        onAlreadyApplied?.();
      } else {
        setError(msg || 'Nộp hồ sơ thất bại. Vui lòng kiểm tra lại.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={open} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle sx={{ fontWeight: 700 }}>
        Ứng tuyển: {job?.title}
      </DialogTitle>
      <DialogContent dividers>
        {success ? (
          <Box sx={{ textAlign: 'center', py: 4 }}>
            <CheckCircleIcon color="success" sx={{ fontSize: 64, mb: 2 }} />
            <Typography variant="h6" fontWeight={700} gutterBottom>
              Nộp hồ sơ thành công!
            </Typography>
            <Typography color="text.secondary">
              Nhà tuyển dụng sẽ xem xét hồ sơ và liên hệ với bạn trong thời gian sớm nhất.
            </Typography>
          </Box>
        ) : (
          <Box component="form" onSubmit={handleSubmit}>
            {error && (
              <Alert severity="error" sx={{ mb: 2 }}>
                {error}
              </Alert>
            )}

            <Typography variant="subtitle2" fontWeight={700} gutterBottom>
              Chọn CV ứng tuyển
            </Typography>

            {loadingCvs ? (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, py: 2 }}>
                <CircularProgress size={20} />
                <Typography variant="body2" color="text.secondary">
                  Đang tải hồ sơ của bạn...
                </Typography>
              </Box>
            ) : cvs.length > 0 ? (
              <RadioGroup
                value={selectedCvId}
                onChange={(e) => setSelectedCvId(e.target.value)}
                sx={{ mb: 2 }}
              >
                {cvs.map((cv) => (
                  <FormControlLabel
                    key={cv.id}
                    value={String(cv.id)}
                    control={<Radio />}
                    label={
                      <Box>
                        <Typography variant="body2" fontWeight={600}>
                          {cv.fileName} {cv.isDefault && '(Mặc định)'}
                        </Typography>
                        {cv.fileSize && (
                          <Typography variant="caption" color="text.secondary">
                            {(cv.fileSize / 1024).toFixed(0)} KB
                          </Typography>
                        )}
                      </Box>
                    }
                  />
                ))}
              </RadioGroup>
            ) : (
              <Alert severity="info" sx={{ mb: 2 }}>
                Bạn chưa có CV nào trong hồ sơ. Vui lòng tải lên CV bên dưới.
              </Alert>
            )}

            <Stack direction={{ xs: 'column', sm: 'row' }} alignItems={{ xs: 'flex-start', sm: 'center' }} spacing={1} sx={{ mb: 3 }}>
              <Button
                variant="outlined"
                component="label"
                startIcon={<CloudUploadIcon />}
                disabled={uploading}
                size="small"
              >
                {uploading ? 'Đang tải lên...' : 'Tải lên CV mới'}
                <input
                  type="file"
                  hidden
                  disabled={uploading}
                  accept={CV_FILE_ACCEPT}
                  onChange={handleFileUpload}
                />
              </Button>
              <Typography variant="caption" color="text.secondary">{CV_FILE_HINT}</Typography>
            </Stack>

            <Divider sx={{ my: 2 }} />

            <Typography variant="subtitle2" fontWeight={700} gutterBottom>
              Thư giới thiệu (Không bắt buộc)
            </Typography>
            <TextField
              fullWidth
              multiline
              rows={4}
              placeholder="Chia sẻ lý do bạn phù hợp với vị trí này..."
              value={coverLetter}
              onChange={(e) => setCoverLetter(e.target.value)}
              inputProps={{ maxLength: 2000 }}
              helperText={`${coverLetter.length}/2000 ký tự`}
            />
          </Box>
        )}
      </DialogContent>
      <DialogActions sx={{ p: 2 }}>
        {success ? (
          <Button variant="contained" onClick={onClose}>
            Đóng
          </Button>
        ) : (
          <>
            <Button onClick={onClose} disabled={submitting}>
              Huỷ
            </Button>
            <Button
              variant="contained"
              onClick={handleSubmit}
              disabled={alreadyApplied || submitting || uploading || (!selectedCvId && cvs.length === 0)}
            >
              {submitting ? 'Đang gửi...' : 'Nộp hồ sơ'}
            </Button>
          </>
        )}
      </DialogActions>
    </Dialog>
  );
}
