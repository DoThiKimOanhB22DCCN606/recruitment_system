import React, { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Collapse,
  LinearProgress,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tooltip,
  Typography,
} from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import ExpandLessIcon from '@mui/icons-material/ExpandLess';
import { atsApi } from '../../api/atsApi';
import { getAtsStageLabel } from '../../utils/atsStageLabels';
import { formatMatchPercentage, matchRelevance } from '../../utils/matchRelevance';
import MatchExplanation from './MatchExplanation';

const COLUMN_COUNT = 7;

const STATUS_LABELS = {
  ACTIVE: { label: 'Đang xử lý', color: 'primary' },
  HIRED: { label: 'Đã tuyển', color: 'success' },
  REJECTED: { label: 'Từ chối', color: 'error' },
  WITHDRAWN: { label: 'Đã rút hồ sơ', color: 'default' },
};

const UNSCORED_REASONS = {
  CV_MISSING: 'CV đã nộp không còn tồn tại',
  CV_UNREADABLE: 'Không đọc được nội dung CV (ảnh chụp hoặc bản scan)',
};

/**
 * AI ranking of a job's applicants by how well the CV each one submitted matches the job description.
 * Scores come from the fine-tuned CV–JD bi-encoder (ATS → /ats/matches → AI matching service). Applicants
 * whose CV cannot be scored are listed last with the reason.
 */
export default function AiRankingPanel({ jobId, stages = [] }) {
  const [ranking, setRanking] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [expandedId, setExpandedId] = useState(null);
  // Explanations are fetched on demand, one per row, and cached until the ranking is recalculated.
  const [explanations, setExplanations] = useState({});

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    setExpandedId(null);
    setExplanations({});
    try {
      const result = await atsApi.getRankedMatches(jobId);
      setRanking(Array.isArray(result) ? result : []);
    } catch (err) {
      setError(err.message || 'Không thể xếp hạng ứng viên bằng AI.');
    } finally {
      setLoading(false);
    }
  }, [jobId]);

  useEffect(() => {
    load();
  }, [load]);

  const loadExplanation = async (applicationId) => {
    setExplanations((current) => ({ ...current, [applicationId]: { loading: true } }));
    try {
      const data = await atsApi.getMatchExplanation(jobId, applicationId);
      setExplanations((current) => ({ ...current, [applicationId]: { data } }));
    } catch (err) {
      setExplanations((current) => ({
        ...current,
        [applicationId]: { error: err.message || 'Không thể giải thích điểm cho hồ sơ này.' },
      }));
    }
  };

  const toggleExplanation = (applicationId) => {
    if (expandedId === applicationId) {
      setExpandedId(null);
      return;
    }
    setExpandedId(applicationId);
    const cached = explanations[applicationId];
    if (!cached || cached.error) loadExplanation(applicationId);
  };

  const stageName = (application) =>
    application.currentStageName
    || stages.find((stage) => stage.id === application.currentStageId)?.name
    || '—';

  return (
    <Paper variant="outlined" sx={{ p: 2, mb: 3, borderRadius: 2 }}>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
        <Box>
          <Typography variant="h6" fontWeight={700}>Xếp hạng ứng viên theo độ phù hợp</Typography>
          <Typography variant="body2" color="text.secondary">
            So sánh CV PDF ứng viên đã nộp với tin tuyển dụng. Kết quả chỉ để tham khảo.
          </Typography>
        </Box>
        <Button size="small" startIcon={<RefreshIcon />} onClick={load} disabled={loading}>
          Tính lại
        </Button>
      </Stack>

      {loading && (
        <Stack direction="row" spacing={1.5} alignItems="center" sx={{ py: 3, justifyContent: 'center' }}>
          <CircularProgress size={22} />
          <Typography color="text.secondary">Đang so sánh CV của từng ứng viên…</Typography>
        </Stack>
      )}

      {!loading && error && <Alert severity="error">{error}</Alert>}

      {!loading && !error && ranking.length === 0 && (
        <Alert severity="info">Chưa có hồ sơ ứng tuyển để xếp hạng.</Alert>
      )}

      {!loading && !error && ranking.length > 0 && (
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell width={48}>#</TableCell>
                <TableCell>Ứng viên</TableCell>
                <TableCell>Đánh giá</TableCell>
                <TableCell width={200}>Độ phù hợp</TableCell>
                <TableCell>Bước hiện tại</TableCell>
                <TableCell>Trạng thái</TableCell>
                <TableCell align="right">Giải thích</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {ranking.map(({ application, percentage, level, score, unscoredReason }, index) => {
                if (!application) return null;
                const unscored = Boolean(unscoredReason) || score == null || percentage == null || level == null;
                const relevance = matchRelevance(level);
                const status = STATUS_LABELS[application.status] || { label: application.status, color: 'default' };
                const value = Math.max(0, Math.min(100, Number(percentage) || 0));
                const expanded = expandedId === application.id;
                const explanation = explanations[application.id];
                return (
                  <React.Fragment key={application.id}>
                  <TableRow hover sx={expanded ? { '& > td': { borderBottom: 'none' } } : undefined}>
                    <TableCell>{!unscored ? index + 1 : '—'}</TableCell>
                    <TableCell>
                      <Typography variant="body2" fontWeight={600}>
                        {application.candidateName || application.candidateEmail || 'Ứng viên'}
                      </Typography>
                      {application.candidateName && application.candidateEmail && (
                        <Typography variant="caption" color="text.secondary">{application.candidateEmail}</Typography>
                      )}
                    </TableCell>
                    <TableCell>
                      {unscored
                        ? <Chip size="small" variant="outlined" label="Chưa chấm điểm" />
                        : <Chip size="small" label={relevance.label} color={relevance.color} />}
                    </TableCell>
                    <TableCell>
                      {unscored ? (
                        <Typography variant="body2" color="text.secondary">
                          {UNSCORED_REASONS[unscoredReason] || 'Không thể chấm điểm CV này'}
                        </Typography>
                      ) : (
                        <Tooltip title={`Cosine: ${Number(score).toFixed(3)}`}>
                          <Stack direction="row" spacing={1} alignItems="center">
                            <LinearProgress
                              variant="determinate"
                              value={value}
                              color={relevance.color === 'default' ? 'inherit' : relevance.color}
                              sx={{ flex: 1, height: 8, borderRadius: 4 }}
                            />
                            <Typography variant="body2" fontWeight={700} sx={{ minWidth: 48, textAlign: 'right' }}>
                              {formatMatchPercentage(percentage)}
                            </Typography>
                          </Stack>
                        </Tooltip>
                      )}
                    </TableCell>
                    <TableCell>{getAtsStageLabel(stageName(application))}</TableCell>
                    <TableCell>
                      <Chip size="small" variant="outlined" label={status.label} color={status.color} />
                    </TableCell>
                    <TableCell align="right">
                      <Button
                        size="small"
                        onClick={() => toggleExplanation(application.id)}
                        disabled={unscored}
                        endIcon={expanded ? <ExpandLessIcon /> : <ExpandMoreIcon />}
                        aria-expanded={expanded}
                        sx={{ textTransform: 'none', whiteSpace: 'nowrap' }}
                      >
                        Vì sao?
                      </Button>
                    </TableCell>
                  </TableRow>
                  <TableRow>
                    <TableCell colSpan={COLUMN_COUNT} sx={{ py: 0, ...(expanded ? {} : { borderBottom: 'none' }) }}>
                      <Collapse in={expanded} timeout="auto" unmountOnExit>
                        {explanation?.loading && (
                          <Stack direction="row" spacing={1.5} alignItems="center" sx={{ py: 2 }}>
                            <CircularProgress size={18} />
                            <Typography variant="body2" color="text.secondary">Đang tải phần giải thích…</Typography>
                          </Stack>
                        )}
                        {explanation?.error && (
                          <Alert
                            severity="error"
                            sx={{ my: 1.5 }}
                            action={(
                              <Button color="inherit" size="small" onClick={() => loadExplanation(application.id)}>
                                Thử lại
                              </Button>
                            )}
                          >
                            {explanation.error}
                          </Alert>
                        )}
                        {explanation?.data && <MatchExplanation explanation={explanation.data} />}
                      </Collapse>
                    </TableCell>
                  </TableRow>
                  </React.Fragment>
                );
              })}
            </TableBody>
          </Table>
        </TableContainer>
      )}
    </Paper>
  );
}
