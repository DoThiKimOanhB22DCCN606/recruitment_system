import React, { useRef, useState } from 'react';
import { formatDateTime } from '../../utils/dates';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Box, Container, Typography, Card, IconButton, Button, Chip, Stack, Tooltip,
} from '@mui/material';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import DeleteIcon from '@mui/icons-material/Delete';
import DownloadIcon from '@mui/icons-material/Download';
import StarIcon from '@mui/icons-material/Star';
import StarBorderIcon from '@mui/icons-material/StarBorder';
import DescriptionIcon from '@mui/icons-material/Description';
import { candidateApi } from '../../api/candidateApi';
import { LoadingState, ErrorState } from '../../components/common/LoadingState';
import { CV_FILE_ACCEPT, CV_FILE_HINT, getCvUploadError, validateCvFile } from '../../utils/cvUpload';

/** Vietnamese message for a failed upload; the service already words 422/503 (AI could not read the CV) for the candidate. */
const uploadErrorMessage = (error) => (
  error?.status === 422 || error?.status === 503 ? error.message : getCvUploadError(error)
);

/** Vietnamese message for a failed delete. */
const deleteErrorMessage = (error) => (
  error?.status === 409
    ? 'CV đang được dùng cho một hồ sơ ứng tuyển đang xử lý nên chưa thể xoá.'
    : 'Không thể xoá CV. Vui lòng thử lại.'
);

/**
 * CV management UI. Uploads go straight to the Candidate Service, which has the AI service read the PDF
 * (a CV without readable text is rejected), stores the file in MinIO (bucket: candidate-cvs) and returns
 * a short-lived presigned download URL for each CV.
 */
export default function CandidateCvPage() {
  const fileInputRef = useRef(null);
  const [uploadError, setUploadError] = useState(null);
  const queryClient = useQueryClient();

  const { data: cvs, isLoading, isError } = useQuery({
    queryKey: ['candidate-cvs'],
    queryFn: candidateApi.listCvs,
  });

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['candidate-cvs'] });

  const uploadMutation = useMutation({
    mutationFn: (file) => candidateApi.uploadCv(file),
    onSuccess: invalidate,
    onError: (error) => setUploadError(uploadErrorMessage(error)),
  });

  const deleteMutation = useMutation({
    mutationFn: (id) => candidateApi.deleteCv(id),
    onSuccess: invalidate,
  });

  const defaultMutation = useMutation({
    mutationFn: (id) => candidateApi.setDefaultCv(id),
    onSuccess: invalidate,
  });

  const handleFileChange = (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    const validationError = validateCvFile(file);
    setUploadError(validationError);
    if (!validationError) uploadMutation.mutate(file);
  };

  if (isLoading) return <LoadingState />;
  if (isError) return <ErrorState />;

  return (
    <Container maxWidth="lg" disableGutters sx={{ ml: 0, pb: 3 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} sx={{ mb: 2.5 }}>
          <Box>
            <Typography variant="h5" fontWeight={700}>CV của tôi</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
              Quản lý CV đã tải lên và chọn CV mặc định. Khi bạn ứng tuyển, AI đánh giá mức độ phù hợp dựa trên CV bạn nộp;
              gợi ý việc làm dựa trên CV mặc định.
            </Typography>
            <Typography variant="body2" color="text.secondary">{CV_FILE_HINT}</Typography>
          </Box>
          <Button variant="contained" startIcon={<UploadFileIcon />} disabled={uploadMutation.isPending} onClick={() => fileInputRef.current?.click()}>
            Tải lên CV
          </Button>
          <input ref={fileInputRef} type="file" accept={CV_FILE_ACCEPT} hidden onChange={handleFileChange} />
        </Stack>

        {uploadMutation.isPending && (
          <Alert severity="info" sx={{ mb: 2 }}>Đang tải lên và đọc nội dung CV…</Alert>
        )}
        {uploadError && (
          <Alert severity="error" sx={{ mb: 2 }} onClose={() => setUploadError(null)}>{uploadError}</Alert>
        )}
        {deleteMutation.error && (
          <Alert severity="error" sx={{ mb: 2 }} onClose={() => deleteMutation.reset()}>
            {deleteErrorMessage(deleteMutation.error)}
          </Alert>
        )}

        {cvs.length === 0 ? (
          <Card sx={{ p: { xs: 3, sm: 6 }, borderRadius: 2, textAlign: 'center' }}>
            <DescriptionIcon sx={{ fontSize: 44, color: 'text.disabled', mb: 1 }} />
            <Typography fontWeight={600}>Bạn chưa tải lên CV nào</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
              Tải CV (PDF có chứa văn bản) lên để ứng tuyển và nhận gợi ý việc làm phù hợp.
            </Typography>
          </Card>
        ) : (
          <Stack spacing={2}>
            {cvs.map((cv) => (
              <Card key={cv.id} sx={{ p: { xs: 2, sm: 2.5 }, borderRadius: 2, border: '1px solid', borderColor: 'divider' }}>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ xs: 'flex-start', sm: 'center' }} justifyContent="space-between">
                  <Stack direction="row" spacing={2} alignItems="center" sx={{ minWidth: 0, flexGrow: 1 }}>
                    <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'center', width: 48, height: 48, flexShrink: 0, borderRadius: 2, bgcolor: 'action.hover', color: 'primary.main' }}>
                      <DescriptionIcon />
                    </Box>
                    <Box sx={{ minWidth: 0 }}>
                      <Stack direction="row" spacing={1} alignItems="center" useFlexGap flexWrap="wrap">
                        <Typography fontWeight={700} sx={{ overflowWrap: 'anywhere' }}>{cv.fileName}</Typography>
                        {cv.isDefault && <Chip size="small" color="warning" label="Mặc định" />}
                        {cv.parseStatus === 'UNREADABLE' && (
                          <Tooltip title="CV không có văn bản đọc được (ví dụ ảnh chụp hoặc bản scan), nên AI không thể đánh giá mức độ phù hợp. Hãy tải lên bản PDF xuất từ Word hoặc trình tạo CV.">
                            <Chip size="small" color="error" variant="outlined" label="AI không đọc được" />
                          </Tooltip>
                        )}
                      </Stack>
                      <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                        {(cv.fileSize / 1024).toFixed(0)} KB · Tải lên lúc {formatDateTime(cv.uploadedAt, true)}
                      </Typography>
                    </Box>
                  </Stack>
                  <Stack direction="row" spacing={0.5} alignItems="center" sx={{ flexShrink: 0, alignSelf: { xs: 'flex-end', sm: 'center' } }}>
                    <IconButton aria-label={`Mở CV ${cv.fileName}`} title="Mở CV" component="a" href={cv.downloadUrl} target="_blank" rel="noreferrer">
                      <DownloadIcon fontSize="small" />
                    </IconButton>
                    <IconButton aria-label={`Đặt ${cv.fileName} làm mặc định`} title="Đặt làm mặc định" disabled={defaultMutation.isPending || cv.isDefault} onClick={() => defaultMutation.mutate(cv.id)}>
                      {cv.isDefault ? <StarIcon color="warning" fontSize="small" /> : <StarBorderIcon fontSize="small" />}
                    </IconButton>
                    <IconButton aria-label={`Xoá CV ${cv.fileName}`} title="Xoá" disabled={deleteMutation.isPending} onClick={() => deleteMutation.mutate(cv.id)}>
                      <DeleteIcon fontSize="small" />
                    </IconButton>
                  </Stack>
                </Stack>
              </Card>
            ))}
          </Stack>
        )}
    </Container>
  );
}
