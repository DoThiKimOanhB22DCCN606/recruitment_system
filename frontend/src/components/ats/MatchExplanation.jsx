import React, { useState } from 'react';
import { Alert, Box, Button, Chip, Collapse, Divider, Stack, Tooltip, Typography } from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import ExpandLessIcon from '@mui/icons-material/ExpandLess';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';
import HelpOutlineIcon from '@mui/icons-material/HelpOutline';
import { Link as RouterLink } from 'react-router-dom';
import { EXPERIENCE_LEVELS, getJobOptionLabel } from '../../utils/jobOptions';

// Sections that move the score less than this are grouped as "negligible" so noise is not over-read.
const SIGNIFICANT_POINTS = 2;
// JD matches below this cosine are shown but labelled as weak.
const STRONG_SIMILARITY = 0.7;

// Fallback labels for the CV sections the AI service reads (it normally sends its own label).
const SECTION_LABELS = {
  headline: 'Chức danh trong CV',
  skills: 'Kỹ năng',
  experienceTitles: 'Vị trí đã làm',
  education: 'Học vấn',
  summary: 'Mục tiêu / Giới thiệu',
  experienceDetails: 'Mô tả kinh nghiệm',
  projects: 'Dự án',
  educationDetails: 'Mô tả học vấn',
  skillDetails: 'Mô tả kỹ năng',
  certifications: 'Chứng chỉ / Giải thưởng',
  languages: 'Ngoại ngữ',
  other: 'Nội dung khác',
  content: 'Nội dung CV',
};


const SENIORITY = {
  FIT: { icon: <CheckCircleIcon fontSize="small" color="success" />, short: 'Kinh nghiệm phù hợp' },
  BELOW: { icon: <ErrorOutlineIcon fontSize="small" color="warning" />, short: 'Ít kinh nghiệm hơn yêu cầu' },
  ABOVE: { icon: <ErrorOutlineIcon fontSize="small" color="warning" />, short: 'Nhiều kinh nghiệm hơn yêu cầu' },
  UNKNOWN: { icon: <HelpOutlineIcon fontSize="small" color="disabled" />, short: 'Tin tuyển dụng không ghi cấp bậc' },
};

const levelLabel = (level) => getJobOptionLabel(EXPERIENCE_LEVELS, level);
const years = (value) => Number(value || 0).toLocaleString('vi-VN', { maximumFractionDigits: 1 });

// Wording per reader: the recruiter judges an applicant; the candidate wants to know what to improve.
const COPY = {
  recruiter: {
    missingSkill: (skill) => skill,
    missingTitle: 'Chưa thấy trong CV',
    missingHint: null,
    who: 'Ứng viên có',
    strengthsEmpty: 'CV chưa có phần nào thật sự khớp với tin tuyển dụng.',
    footer: 'Đánh giá tự động, chỉ để tham khảo và không thay thế đánh giá của bạn.',
  },
  candidate: {
    missingSkill: (skill) => skill,
    missingTitle: 'Nên bổ sung',
    missingHint: 'Nếu bạn đã có những kỹ năng này, hãy ghi rõ trong CV rồi tải lên lại để gợi ý chính xác hơn.',
    who: 'Bạn có',
    strengthsEmpty: 'CV của bạn chưa có phần nào thật sự khớp với tin tuyển dụng này.',
    footer: 'Đánh giá tự động, chỉ để tham khảo.',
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
  const label = section.label || SECTION_LABELS[section.key] || section.key;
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
          {unread ? 'không được xét' : formatPoints(section.contribution)}
        </Typography>
      </Stack>
      <Box sx={{ pl: { xs: 0, sm: '162px' }, mt: 0.5 }}>
        <Typography variant="body2" sx={{ display: 'flex', gap: 1 }}>
          <Box component="span" sx={{ color: 'text.secondary', minWidth: 120, flexShrink: 0 }}>CV:</Box>
          <span>
            {section.text}
            {section.partiallyRead && (
              <Box component="span" sx={{ color: 'text.secondary' }}> (chỉ phần đầu được xét)</Box>
            )}
          </span>
        </Typography>
        <Typography variant="body2" sx={{ display: 'flex', gap: 1, mt: 0.25 }}>
          <Box component="span" sx={{ color: 'text.secondary', minWidth: 120, flexShrink: 0 }}>Đoạn gần nhất trong tin:</Box>
          {match ? (
            <Tooltip title={`Độ tương đồng: ${Number(match.similarity).toFixed(3)}${match.label ? ` · ${match.label}` : ''}`}>
              <span style={{ opacity: match.truncated ? 0.6 : 1 }}>
                “{match.text}”
                {weak && <Chip size="small" variant="outlined" label="tương đồng yếu" sx={{ ml: 1, height: 20 }} />}
                {match.truncated && (
                  <Chip size="small" variant="outlined" label="nằm ngoài phần được xét" sx={{ ml: 1, height: 20 }} />
                )}
              </span>
            </Tooltip>
          ) : (
            <Box component="span" sx={{ color: 'text.secondary', fontStyle: 'italic' }}>
              Không có đoạn tương ứng trong tin tuyển dụng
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
function ChecklistRow({ icon, title, children }) {
  return (
    <Stack direction="row" spacing={1.5} alignItems="flex-start">
      <Box sx={{ pt: '2px' }}>{icon}</Box>
      <Box sx={{ flex: 1, minWidth: 0 }}>
        <Typography variant="body2" fontWeight={700}>{title}</Typography>
        {children}
      </Box>
    </Stack>
  );
}

/**
 * Why an applicant got their AI score. The default view is a short checklist (skills, experience level and the
 * CV parts that match best), like job boards show it; the per-section model breakdown is under "Chi tiết kỹ thuật".
 * Section contributions come from the model itself (score drop when the section is left out); skills and
 * seniority are transparent rules and do not affect the score.
 */
export default function MatchExplanation({ explanation, audience = 'recruiter' }) {
  const copy = COPY[audience] || COPY.recruiter;
  const fromPdf = explanation.source === 'CV_PDF';
  const [showTechnical, setShowTechnical] = useState(false);
  const [showMinor, setShowMinor] = useState(false);
  const sections = [...(explanation.sections || [])].sort((a, b) => b.contribution - a.contribution);
  const max = Math.max(...sections.map((section) => Math.abs(section.contribution || 0)), 1);
  const isSignificant = (section) => !section.truncated && Math.abs(section.contribution || 0) >= SIGNIFICANT_POINTS;
  const significant = sections.filter(isSignificant);
  const minor = sections.filter((section) => !isSignificant(section));
  const strengths = significant.filter((section) => section.contribution > 0).slice(0, 2)
    .map((section) => section.label || SECTION_LABELS[section.key] || section.key);
  const { matched = [], missing = [] } = explanation.skills || {};
  const totalSkills = matched.length + missing.length;
  const seniority = explanation.seniority || { fit: 'UNKNOWN' };
  const seniorityView = SENIORITY[seniority.fit] || SENIORITY.UNKNOWN;

  const summary = [
    totalSkills > 0 && `Đáp ứng ${matched.length}/${totalSkills} kỹ năng yêu cầu`,
    explanation.seniority && (seniority.fit === 'FIT' && seniority.jobLevel ? `Kinh nghiệm phù hợp cấp ${levelLabel(seniority.jobLevel)}` : seniorityView.short),
    strengths.length > 0 && `Điểm mạnh: ${strengths.join(', ')}`,
  ].filter(Boolean).join(' · ');

  const skillIcon = totalSkills === 0
    ? <HelpOutlineIcon fontSize="small" color="disabled" />
    : missing.length === 0
      ? <CheckCircleIcon fontSize="small" color="success" />
      : <ErrorOutlineIcon fontSize="small" color="warning" />;

  return (
    <Stack spacing={2} sx={{ py: 1.5, px: { xs: 0, md: 2 } }}>
      <Typography variant="body2" fontWeight={600}>{summary}</Typography>

      <Stack spacing={1.75}>
        <ChecklistRow icon={skillIcon} title={fromPdf ? "Kỹ năng yêu cầu trong CV PDF đã nộp" : "Kỹ năng yêu cầu"}>
          {totalSkills === 0 ? (
            <Typography variant="body2" color="text.secondary">Tin tuyển dụng không liệt kê kỹ năng.</Typography>
          ) : (
            <>
              <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.75} sx={{ mt: 0.75 }}>
                {matched.map((skill) => (
                  <Chip key={`m-${skill}`} size="small" color="success" icon={<CheckCircleIcon />} label={skill} />
                ))}
              </Stack>
              {missing.length > 0 && (
                <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.75} alignItems="center" sx={{ mt: 0.75 }}>
                  <Typography variant="caption" color="text.secondary">{copy.missingTitle}:</Typography>
                  {missing.map((skill) => (
                    <Chip key={`x-${skill}`} size="small" variant="outlined" label={copy.missingSkill(skill)} />
                  ))}
                </Stack>
              )}
              {copy.missingHint && missing.length > 0 && (
                <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.75 }}>
                  {copy.missingHint}{' '}
                  <RouterLink to="/candidate/cvs">Quản lý CV</RouterLink>
                </Typography>
              )}
            </>
          )}
        </ChecklistRow>

        {explanation.seniority && <ChecklistRow icon={seniorityView.icon} title="Kinh nghiệm">
          <Typography variant="body2" color="text.secondary">
            {seniorityView.short}
            {seniority.jobLevel ? `: tin tuyển cấp ${levelLabel(seniority.jobLevel)} (${seniority.expectedRange} năm), ` : ': '}
            {copy.who.toLowerCase()} khoảng {years(seniority.candidateYears)} năm.
          </Typography>
        </ChecklistRow>}

        <ChecklistRow
          icon={strengths.length > 0 ? <CheckCircleIcon fontSize="small" color="success" /> : <HelpOutlineIcon fontSize="small" color="disabled" />}
          title="Phần CV khớp nhất"
        >
          <Typography variant="body2" color="text.secondary">
            {strengths.length > 0 ? strengths.join(', ') : copy.strengthsEmpty}
          </Typography>
        </ChecklistRow>
      </Stack>

      <Stack direction="row" justifyContent="space-between" alignItems="center" spacing={1}>
        <Typography variant="caption" color="text.secondary">{copy.footer}</Typography>
        <Button
          size="small"
          onClick={() => setShowTechnical((current) => !current)}
          endIcon={showTechnical ? <ExpandLessIcon /> : <ExpandMoreIcon />}
          sx={{ textTransform: 'none', color: 'text.secondary', flexShrink: 0 }}
        >
          Chi tiết kỹ thuật
        </Button>
      </Stack>

      <Collapse in={showTechnical} unmountOnExit>
        <Box sx={{ p: 2, borderRadius: 2, bgcolor: 'grey.50', border: '1px dashed', borderColor: 'divider' }}>
          <Typography variant="subtitle2" fontWeight={700}>Mức đóng góp của từng phần CV</Typography>
          <Typography variant="caption" color="text.secondary">
            Số điểm phần trăm độ phù hợp giảm đi nếu bỏ phần đó khỏi CV. Giá trị âm nghĩa là phần đó làm CV kém giống
            tin tuyển dụng hơn.
          </Typography>
          {significant.length === 0 ? (
            <Alert severity="info" variant="outlined" sx={{ mt: 1 }}>
              Không phần nào của CV làm điểm thay đổi quá {SIGNIFICANT_POINTS} điểm.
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
                {minor.some((section) => section.truncated) ? ' hoặc không được xét' : ''})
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

          <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 1.5 }}>
            Điểm được tính bằng mô hình so khớp ngữ nghĩa giữa toàn bộ CV và tin tuyển dụng; mô hình chỉ xét phần đầu
            của mỗi văn bản. "Đoạn gần nhất trong tin" là đoạn giống phần CV đó nhất, dùng để đối chiếu chứ không phải lý
            do của điểm. Kỹ năng và kinh nghiệm ở trên là quy tắc so khớp đơn giản và không làm thay đổi điểm. Thông
            tin liên hệ và mốc thời gian không được đưa vào so khớp.
          </Typography>
        </Box>
      </Collapse>
    </Stack>
  );
}
