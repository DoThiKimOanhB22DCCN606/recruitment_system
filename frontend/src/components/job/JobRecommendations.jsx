import React, { useState } from 'react';
import { Alert, Box, Button, Chip, CircularProgress, Collapse, Divider, Stack, Typography } from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import ExpandLessIcon from '@mui/icons-material/ExpandLess';
import { Link as RouterLink } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { candidateApi } from '../../api/candidateApi';
import { formatMatchPercentage, matchRelevance } from '../../utils/matchRelevance';
import MatchExplanation from '../ats/MatchExplanation';
import ApplyModal from './ApplyModal';
import JobCard from './JobCard';

const explanationError = (error) => {
  if (error?.status === 404) return 'Việc làm này không còn tuyển. Hãy bấm "Cập nhật gợi ý".';
  if (error?.status === 400) return 'Tải CV lên để xem vì sao công việc được gợi ý.';
  if (error?.status === 422) return 'Không đọc được nội dung CV mặc định của bạn.';
  if (error?.status === 503) return 'Tính năng gợi ý đang tạm gián đoạn. Vui lòng thử lại sau ít phút.';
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
        <Typography variant="body2" color="text.secondary">Đang so sánh CV của bạn với tin tuyển dụng…</Typography>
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

/** Why the list is empty: no CV, a default CV the AI cannot read, or simply no matching job. */
function EmptyRecommendations({ cvs }) {
  const defaultCv = (cvs || []).find((cv) => cv.isDefault);
  if (cvs && !defaultCv) {
    return (
      <Alert severity="info">
        Gợi ý việc làm dựa trên CV của bạn. Hãy <RouterLink to="/candidate/cvs">tải CV lên</RouterLink> để nhận gợi ý.
      </Alert>
    );
  }
  if (defaultCv?.parseStatus === 'UNREADABLE') {
    return (
      <Alert severity="warning">
        Không đọc được nội dung CV mặc định ({defaultCv.fileName}), có thể vì đó là ảnh chụp hoặc bản scan. Hãy{' '}
        <RouterLink to="/candidate/cvs">tải lên CV dạng PDF có chứa văn bản</RouterLink> và đặt làm mặc định.
      </Alert>
    );
  }
  return (
    <Alert severity="info">
      Chưa có việc làm đang tuyển phù hợp với CV mặc định của bạn{defaultCv ? ` (${defaultCv.fileName})` : ''}. Hãy cập
      nhật CV với kỹ năng, kinh nghiệm và học vấn rồi <RouterLink to="/candidate/cvs">tải lên lại</RouterLink> để nhận
      gợi ý chính xác hơn.
    </Alert>
  );
}

/** AI job recommendations for the signed-in candidate, based on their default CV; a tab of the job search page. */
export default function JobRecommendations() {
  const { data, isLoading, error, refetch, isFetching } = useQuery({
    queryKey: ['candidate-job-recommendations'],
    queryFn: candidateApi.getRecommendations,
    staleTime: 5 * 60 * 1000,
  });
  const { data: cvs } = useQuery({ queryKey: ['candidate-cvs'], queryFn: candidateApi.listCvs });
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
          Việc làm phù hợp nhất với CV mặc định của bạn. Những việc bạn đã ứng tuyển được ẩn đi.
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
      {!isLoading && !error && recommendations.length === 0 && <EmptyRecommendations cvs={cvs} />}
      <Stack spacing={1.5}>
        {recommendations.map(({ job, percentage, level }) => {
          const open = openExplanations.has(job.id);
          return (
            <JobCard
              key={job.id}
              job={job}
              aside={(
                <Stack spacing={0.5} sx={{ minWidth: 120, alignItems: { xs: 'flex-start', sm: 'flex-end' } }}>
                  <Typography variant="h5" fontWeight={700} color={matchRelevance(level).color === 'default' ? 'text.primary' : `${matchRelevance(level).color}.main`}>
                    {formatMatchPercentage(percentage)}
                  </Typography>
                  <Chip size="small" label={matchRelevance(level).label} color={matchRelevance(level).color} />
                </Stack>
              )}
              actions={(
                <Stack direction="row" spacing={1}>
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
              )}
            >
              <Collapse in={open} unmountOnExit>
                <Divider sx={{ my: 1.5 }} />
                <RecommendationExplanation jobId={job.id} />
              </Collapse>
            </JobCard>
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
