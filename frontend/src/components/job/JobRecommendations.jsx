import React, { useState } from 'react';
import { Alert, Box, Button, Chip, CircularProgress, Collapse, Divider, Paper, Stack, Typography } from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import ExpandLessIcon from '@mui/icons-material/ExpandLess';
import { Link as RouterLink } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { candidateApi } from '../../api/candidateApi';
import { formatMatchPercentage, matchRelevance } from '../../utils/matchRelevance';
import MatchExplanation from '../ats/MatchExplanation';
import ApplyModal from './ApplyModal';

const explanationError = (error) => {
  if (error?.status === 404) return 'Việc làm này không còn tuyển. Hãy bấm "Cập nhật gợi ý".';
  if (error?.status === 503) return 'Dịch vụ AI đang tạm thời gián đoạn. Vui lòng thử lại sau ít phút.';
  return 'Không thể tải giải thích cho việc làm này.';
};

/** "Vì sao gợi ý?" panel: fetched only when opened, then cached by react-query per job. */
function RecommendationExplanation({ jobId }) {
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['candidate-recommendation-explanation', jobId],
    queryFn: () => candidateApi.getRecommendationExplanation(jobId),
    staleTime: 5 * 60 * 1000,
    retry: false,
  });
  if (isLoading) {
    return (
      <Stack direction="row" spacing={1} alignItems="center" sx={{ py: 2 }}>
        <CircularProgress size={18} />
        <Typography variant="body2" color="text.secondary">Đang phân tích hồ sơ của bạn với tin tuyển dụng...</Typography>
      </Stack>
    );
  }
  if (error) {
    return (
      <Alert severity="warning" sx={{ my: 1 }} action={<Button size="small" onClick={() => refetch()}>Thử lại</Button>}>
        {explanationError(error)}
      </Alert>
    );
  }
  return <MatchExplanation explanation={data} audience="candidate" />;
}

/** AI job recommendations for the signed-in candidate; shown as a tab of the job search page. */
export default function JobRecommendations() {
  const { data, isLoading, error, refetch, isFetching } = useQuery({
    queryKey: ['candidate-job-recommendations'],
    queryFn: candidateApi.getRecommendations,
    staleTime: 5 * 60 * 1000,
  });
  const [openExplanations, setOpenExplanations] = useState(() => new Set());
  const [applyJob, setApplyJob] = useState(null);
  // Jobs applied to here are hidden at once; the next refetch drops them on the server side too.
  const [appliedIds, setAppliedIds] = useState(() => new Set());
  const recommendations = (Array.isArray(data) ? data : data?.content || [])
    .filter((item) => item?.job && !appliedIds.has(item.job.id));

  const toggleExplanation = (jobId) => setOpenExplanations((current) => {
    const next = new Set(current);
    if (next.has(jobId)) next.delete(jobId); else next.add(jobId);
    return next;
  });

  const closeApply = () => {
    const applied = applyJob && appliedIds.has(applyJob.id);
    setApplyJob(null);
    if (applied) refetch();
  };

  return (
    <Box>
      <Stack direction={{ xs: 'column', sm: 'row' }} alignItems={{ sm: 'flex-start' }} justifyContent="space-between" gap={1} sx={{ mb: 2 }}>
        <Typography color="text.secondary">
          Gợi ý dựa trên mức độ phù hợp giữa hồ sơ của bạn (kỹ năng, kinh nghiệm, học vấn) và mô tả công việc, do mô hình AI
          đánh giá. Các việc làm bạn đã ứng tuyển không được hiển thị. Bấm "Vì sao gợi ý?" để xem phần hồ sơ nào phù hợp và
          kỹ năng nào nên bổ sung.
        </Typography>
        <Button onClick={() => refetch()} disabled={isFetching} sx={{ flexShrink: 0 }}>Cập nhật gợi ý</Button>
      </Stack>
      {isLoading && <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}><CircularProgress /></Box>}
      {error && (
        <Alert severity="error">
          {error.status === 503
            ? 'Dịch vụ gợi ý việc làm đang tạm thời gián đoạn. Vui lòng thử lại sau ít phút.'
            : 'Không thể tải gợi ý việc làm.'}
        </Alert>
      )}
      {!isLoading && !error && recommendations.length === 0 && (
        <Alert severity="info">
          Chưa có việc làm đang tuyển phù hợp với hồ sơ của bạn. Hãy bổ sung kỹ năng, kinh nghiệm và học vấn trong{' '}
          <RouterLink to="/candidate/profile">hồ sơ</RouterLink> để nhận gợi ý chính xác hơn.
        </Alert>
      )}
      <Stack spacing={1.5}>
        {recommendations.map(({ job, percentage, level }) => {
          const open = openExplanations.has(job.id);
          return (
            <Paper key={job.id} elevation={1} sx={{ p: { xs: 2, sm: 2.5 }, transition: 'box-shadow 0.2s', '&:hover': { boxShadow: (theme) => theme.customShadows.lg } }}>
              <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" gap={1}>
                <Box>
                  <Typography component={RouterLink} to={`/jobs/${job.id}`} variant="h6" fontWeight={650} sx={{ textDecoration: 'none' }}>
                    {job.title}
                  </Typography>
                  <Typography color="text.secondary">{[job.companyName, job.location, job.workType].filter(Boolean).join(' · ')}</Typography>
                  {job.skills?.length > 0 && <Typography variant="body2" sx={{ mt: 1 }}>Kỹ năng: {job.skills.join(', ')}</Typography>}
                </Box>
                <Stack spacing={0.5} sx={{ minWidth: 140, alignItems: { xs: 'flex-start', sm: 'flex-end' } }}>
                  <Chip size="small" label={matchRelevance(level).label} color={matchRelevance(level).color} />
                  <Typography fontWeight={700}>{formatMatchPercentage(percentage)}</Typography>
                  <Typography variant="caption" color="text.secondary">Độ phù hợp</Typography>
                </Stack>
              </Stack>
              <Stack direction="row" spacing={1} sx={{ mt: 1.5 }}>
                <Button
                  size="small"
                  onClick={() => toggleExplanation(job.id)}
                  startIcon={open ? <ExpandLessIcon /> : <ExpandMoreIcon />}
                  sx={{ textTransform: 'none' }}
                >
                  Vì sao gợi ý?
                </Button>
                <Button size="small" variant="contained" onClick={() => setApplyJob({ id: job.id, title: job.title })}>
                  Ứng tuyển
                </Button>
              </Stack>
              <Collapse in={open} unmountOnExit>
                <Divider sx={{ my: 1 }} />
                <RecommendationExplanation jobId={job.id} />
              </Collapse>
            </Paper>
          );
        })}
      </Stack>
      {applyJob && (
        <ApplyModal
          open
          job={applyJob}
          onClose={closeApply}
          onSuccess={() => setAppliedIds((current) => new Set(current).add(applyJob.id))}
        />
      )}
    </Box>
  );
}
