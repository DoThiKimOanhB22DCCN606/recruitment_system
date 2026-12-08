import React, { useState } from 'react';
import { Alert, Box, Button, Chip, Collapse, Divider, Stack, Tooltip, Typography } from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import ExpandLessIcon from '@mui/icons-material/ExpandLess';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';
import HelpOutlineIcon from '@mui/icons-material/HelpOutline';
import { Link as RouterLink } from 'react-router-dom';

// Sections that move the score less than this are grouped as "negligible" so noise is not over-read.
const SIGNIFICANT_POINTS = 2;
// JD matches below this cosine are shown but labelled as weak.
const STRONG_SIMILARITY = 0.7;

const SECTION_LABELS = {
  headline: 'Tiêu đề hồ sơ',
  skills: 'Kỹ năng',
  experienceTitles: 'Vị trí đã làm',
  education: 'Học vấn',
  summary: 'Giới thiệu bản thân',
  experienceDetails: 'Mô tả kinh nghiệm',
  educationDetails: 'Mô tả học vấn',
};

const LEVEL_LABELS = {
  INTERN: 'Thực tập',
  JUNIOR: 'Junior',
  MID: 'Middle',
  SENIOR: 'Senior',
  LEAD: 'Lead',
};

const SENIORITY = {
  FIT: { icon: <CheckCircleIcon fontSize="small" color="success" />, text: 'phù hợp với cấp độ yêu cầu' },
  BELOW: { icon: <ErrorOutlineIcon fontSize="small" color="warning" />, text: 'ít kinh nghiệm hơn mức yêu cầu' },
  ABOVE: { icon: <ErrorOutlineIcon fontSize="small" color="warning" />, text: 'nhiều kinh nghiệm hơn mức yêu cầu' },
  UNKNOWN: { icon: <HelpOutlineIcon fontSize="small" color="disabled" />, text: 'tin tuyển dụng chưa ghi cấp độ' },
};

// Wording per reader: the recruiter judges an applicant; the candidate wants to know what to improve.
const COPY = {
  recruiter: {
    sectionsTitle: 'Phần hồ sơ ảnh hưởng đến điểm',
    missingSkill: (skill) => `Thiếu: ${skill}`,
    missingHint: null,
    profileYears: 'Hồ sơ',
    footer: 'Điểm và mức đóng góp do mô hình AI tính. Kỹ năng và cấp độ kinh nghiệm là quy tắc so khớp đơn giản, không phải '
      + 'mô hình, và không làm thay đổi điểm. Kết quả chỉ để tham khảo, không thay thế đánh giá của nhà tuyển dụng.',
  },
  candidate: {
    sectionsTitle: 'Phần hồ sơ của bạn ảnh hưởng đến độ phù hợp',
    missingSkill: (skill) => `Bổ sung: ${skill}`,
    missingHint: 'Nếu bạn đã có các kỹ năng còn thiếu, hãy thêm chúng vào hồ sơ để gợi ý chính xác hơn.',
    profileYears: 'Bạn có',
    footer: 'Độ phù hợp và mức đóng góp do mô hình AI tính. Kỹ năng và cấp độ kinh nghiệm là quy tắc so khớp đơn giản, '
      + 'không phải mô hình, và không làm thay đổi độ phù hợp. Đây chỉ là gợi ý tham khảo, không phải kết quả xét tuyển.',
  },
};

const formatPoints = (value) => {
  const number = Number(value) || 0;
  const rounded = Math.abs(number) < 0.05 ? 0 : number;
  return `${rounded > 0 ? '+' : ''}${rounded.toFixed(1)} điểm`;
};

/** Diverging bar: green to the right for sections that raise the score, red to the left for those that lower it. */
function ContributionBar({ value, max, disabled }) {
  const width = max > 0 ? Math.min(50, (Math.abs(value) / max) * 50) : 0;
  const positive = value >= 0;
  return (
    <Box sx={{ position: 'relative', height: 10, bgcolor: 'action.hover', borderRadius: 5, flex: 1, minWidth: 120 }}>
      <Box sx={{ position: 'absolute', left: '50%', top: -2, bottom: -2, width: '1px', bgcolor: 'divider' }} />
      {!disabled && width > 0 && (
        <Box
          sx={{
            position: 'absolute',
            top: 0,
            bottom: 0,
            borderRadius: 5,
            bgcolor: positive ? 'success.main' : 'error.main',
            left: positive ? '50%' : `${50 - width}%`,
            width: `${width}%`,
          }}
        />
      )}
    </Box>
  );
}

/** One CV section: its effect on the score, what the CV says, and the closest piece of the JD. */
function SectionRow({ section, max }) {
  const label = SECTION_LABELS[section.key] || section.label || section.key;
  const unread = section.truncated;
  const match = section.jdMatch;
  const weak = match && match.similarity < STRONG_SIMILARITY;
  return (
    <Box>
      <Stack direction="row" spacing={1.5} alignItems="center" sx={{ opacity: unread ? 0.5 : 1 }}>
        <Typography variant="body2" fontWeight={600} sx={{ width: 150, flexShrink: 0 }}>{label}</Typography>
        <ContributionBar value={section.contribution} max={max} disabled={unread} />
        <Typography
          variant="body2"
          fontWeight={700}
          sx={{ width: 110, flexShrink: 0, textAlign: 'right' }}
          color={unread ? 'text.disabled' : section.contribution >= 0 ? 'success.main' : 'error.main'}
        >
          {unread ? 'không được đọc' : formatPoints(section.contribution)}
        </Typography>
      </Stack>
      <Box sx={{ pl: { xs: 0, sm: '162px' }, mt: 0.5 }}>
        <Typography variant="body2" sx={{ display: 'flex', gap: 1 }}>
          <Box component="span" sx={{ color: 'text.secondary', minWidth: 120, flexShrink: 0 }}>Hồ sơ:</Box>
          <span>
            {section.text}
            {section.partiallyRead && (
              <Box component="span" sx={{ color: 'text.secondary' }}> (mô hình chỉ đọc phần đầu)</Box>
            )}
          </span>
        </Typography>
        <Typography variant="body2" sx={{ display: 'flex', gap: 1, mt: 0.25 }}>
          <Box component="span" sx={{ color: 'text.secondary', minWidth: 120, flexShrink: 0 }}>Gần nhất trong JD:</Box>
          {match ? (
            <Tooltip title={`Độ tương đồng: ${Number(match.similarity).toFixed(3)}${match.label ? ` · ${match.label}` : ''}`}>
              <span style={{ opacity: match.truncated ? 0.6 : 1 }}>
                “{match.text}”
                {weak && <Chip size="small" variant="outlined" label="tương đồng yếu" sx={{ ml: 1, height: 20 }} />}
                {match.truncated && (
                  <Chip size="small" variant="outlined" label="mô hình không đọc tới đoạn JD này" sx={{ ml: 1, height: 20 }} />
                )}
              </span>
            </Tooltip>
          ) : (
            <Box component="span" sx={{ color: 'text.secondary', fontStyle: 'italic' }}>
              Không có đoạn tương ứng trong JD
            </Box>
          )}
        </Typography>
      </Box>
    </Box>
  );
}

/**
 * Why an applicant got their AI score. Section contributions come from the model itself (score drop when the
 * section is left out); skills and seniority are transparent rules and do not affect the score.
 */
export default function MatchExplanation({ explanation, audience = 'recruiter' }) {
  const copy = COPY[audience] || COPY.recruiter;
  const [showMinor, setShowMinor] = useState(false);
  const sections = [...(explanation.sections || [])].sort((a, b) => b.contribution - a.contribution);
  const max = Math.max(...sections.map((section) => Math.abs(section.contribution || 0)), 1);
  const isSignificant = (section) => !section.truncated && Math.abs(section.contribution || 0) >= SIGNIFICANT_POINTS;
  const significant = sections.filter(isSignificant);
  const minor = sections.filter((section) => !isSignificant(section));
  const { matched = [], missing = [] } = explanation.skills || {};
  const seniority = explanation.seniority || { fit: 'UNKNOWN' };
  const seniorityView = SENIORITY[seniority.fit] || SENIORITY.UNKNOWN;

  return (
    <Stack spacing={2} sx={{ py: 1.5, px: { xs: 0, md: 2 } }}>
      <Box>
        <Typography variant="subtitle2" fontWeight={700}>{copy.sectionsTitle}</Typography>
        <Typography variant="caption" color="text.secondary">
          Theo mô hình AI: số điểm phần trăm bị mất nếu bỏ phần đó khỏi hồ sơ. Giá trị âm nghĩa là phần đó làm hồ sơ
          kém giống mô tả công việc hơn.
        </Typography>
        {significant.length === 0 ? (
          <Alert severity="info" variant="outlined" sx={{ mt: 1 }}>
            Không phần nào của hồ sơ thay đổi điểm quá {SIGNIFICANT_POINTS} điểm: toàn bộ hồ sơ ít liên quan đến mô tả
            công việc.
          </Alert>
        ) : (
          <Stack spacing={1.5} sx={{ mt: 1.5 }} divider={<Divider flexItem sx={{ borderStyle: 'dashed' }} />}>
            {significant.map((section) => (
              <SectionRow key={section.key} section={section} max={max} />
            ))}
          </Stack>
        )}

        {minor.length > 0 && (
          <Box sx={{ mt: 1 }}>
            <Button
              size="small"
              onClick={() => setShowMinor((current) => !current)}
              startIcon={showMinor ? <ExpandLessIcon /> : <ExpandMoreIcon />}
              sx={{ textTransform: 'none', color: 'text.secondary' }}
            >
              {minor.length} phần ảnh hưởng không đáng kể (dưới ±{SIGNIFICANT_POINTS} điểm
              {minor.some((section) => section.truncated) ? ' hoặc không được đọc' : ''})
            </Button>
            <Collapse in={showMinor} unmountOnExit>
              <Stack spacing={1.5} sx={{ mt: 1, opacity: 0.75 }} divider={<Divider flexItem sx={{ borderStyle: 'dashed' }} />}>
                {minor.map((section) => (
                  <SectionRow key={section.key} section={section} max={max} />
                ))}
              </Stack>
            </Collapse>
          </Box>
        )}

        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 1 }}>
          “Gần nhất trong JD” là đoạn của tin tuyển dụng giống phần hồ sơ đó nhất theo mô hình. Mô hình so sánh toàn bộ hồ
          sơ với toàn bộ JD, nên đây là đối chiếu tham khảo, không phải lý do của điểm. Khi nhiều phần hồ sơ cùng nói về
          một nội dung (ví dụ kỹ năng lặp lại ở phần giới thiệu), bỏ riêng một phần sẽ ít làm giảm điểm.
        </Typography>
      </Box>

      <Divider />

      <Stack direction={{ xs: 'column', md: 'row' }} spacing={3}>
        <Box sx={{ flex: 1 }}>
          <Typography variant="subtitle2" fontWeight={700}>Kỹ năng yêu cầu</Typography>
          {matched.length + missing.length === 0 ? (
            <Typography variant="body2" color="text.secondary">Tin tuyển dụng chưa liệt kê kỹ năng.</Typography>
          ) : (
            <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.75} sx={{ mt: 0.75 }}>
              {matched.map((skill) => (
                <Chip key={`m-${skill}`} size="small" color="success" icon={<CheckCircleIcon />} label={skill} />
              ))}
              {missing.map((skill) => (
                <Chip key={`x-${skill}`} size="small" variant="outlined" label={copy.missingSkill(skill)} />
              ))}
            </Stack>
          )}
          {copy.missingHint && missing.length > 0 && (
            <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.75 }}>
              {copy.missingHint}{' '}
              <RouterLink to="/candidate/profile">Cập nhật hồ sơ</RouterLink>
            </Typography>
          )}
        </Box>
        <Box sx={{ flex: 1 }}>
          <Typography variant="subtitle2" fontWeight={700}>Cấp độ kinh nghiệm</Typography>
          <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 0.75 }}>
            {seniorityView.icon}
            <Typography variant="body2">
              {seniority.jobLevel
                ? `Yêu cầu ${LEVEL_LABELS[seniority.jobLevel] || seniority.jobLevel} (${seniority.expectedRange} năm) · `
                : ''}
              {copy.profileYears} ~{Number(seniority.candidateYears || 0).toLocaleString('vi-VN')} năm: {seniorityView.text}
            </Typography>
          </Stack>
        </Box>
      </Stack>

      <Typography variant="caption" color="text.secondary">
        {copy.footer}
      </Typography>
    </Stack>
  );
}
