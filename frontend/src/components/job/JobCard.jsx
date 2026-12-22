import React from 'react';
import { Box, Card, Chip, Stack, Typography } from '@mui/material';
import PlaceOutlinedIcon from '@mui/icons-material/PlaceOutlined';
import WorkOutlineIcon from '@mui/icons-material/WorkOutline';
import TrendingUpIcon from '@mui/icons-material/TrendingUp';
import { Link as RouterLink } from 'react-router-dom';
import JobCompanyHeader from './JobCompanyHeader';
import { EXPERIENCE_LEVELS, WORK_TYPES, getJobOptionLabel } from '../../utils/jobOptions';
import { deadlineText, formatRelative, formatSalaryRange, isClosingSoon, isNewPosting } from '../../utils/jobFormat';

const MAX_SKILLS = 4;

function Meta({ icon, children }) {
  return (
    <Stack direction="row" spacing={0.5} alignItems="center" sx={{ color: 'text.secondary', minWidth: 0 }}>
      {icon}
      <Typography variant="body2" noWrap>{children}</Typography>
    </Stack>
  );
}

/**
 * Job listing card in the style of Vietnamese job boards: company, title, salary up front, then location,
 * work type, level, a few skills and the posting age / deadline. `aside` renders on the right (the AI fit
 * chip on recommendations), `actions` below the card body; with actions the card is not one big link.
 */
export default function JobCard({ job, aside, actions, children }) {
  const closed = job.status === 'CLOSED';
  const skills = job.skills || [];
  const linkProps = actions ? {} : { component: RouterLink, to: `/jobs/${job.id}` };
  const posted = formatRelative(job.publishedAt);
  const deadline = !closed && job.expiresAt ? deadlineText(job.expiresAt) : '';

  return (
    <Card
      {...linkProps}
      sx={{
        display: 'block', textDecoration: 'none', p: { xs: 2, sm: 2.5 }, borderRadius: 2,
        border: '1px solid', borderColor: 'divider', transition: 'box-shadow 0.2s, border-color 0.2s',
        '&:hover': { boxShadow: 4, borderColor: 'primary.light' },
        opacity: closed ? 0.75 : 1,
      }}
    >
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" gap={1.5}>
        <Box sx={{ minWidth: 0, flex: 1 }}>
          <JobCompanyHeader job={job}>
            <Stack direction="row" spacing={1} alignItems="center" useFlexGap flexWrap="wrap">
              <Typography
                variant="h6"
                fontWeight={700}
                color="text.primary"
                {...(actions ? { component: RouterLink, to: `/jobs/${job.id}` } : {})}
                sx={{ textDecoration: 'none', lineHeight: 1.3, '&:hover': actions ? { color: 'primary.main' } : undefined }}
              >
                {job.title}
              </Typography>
              {closed && <Chip size="small" label="Đã ngừng tuyển" />}
              {!closed && isNewPosting(job.publishedAt) && <Chip size="small" color="success" label="Mới" />}
              {!closed && isClosingSoon(job.expiresAt) && <Chip size="small" color="warning" label="Sắp hết hạn" />}
            </Stack>
          </JobCompanyHeader>
          <Typography variant="subtitle1" fontWeight={700} color="primary.main" sx={{ mt: 1.25 }}>
            {formatSalaryRange(job.salaryMin, job.salaryMax, job.salaryCurrency)}
          </Typography>
        </Box>
        {aside}
      </Stack>

      <Stack direction="row" spacing={2} useFlexGap flexWrap="wrap" sx={{ mt: 1 }}>
        {job.location && <Meta icon={<PlaceOutlinedIcon fontSize="small" />}>{job.location}</Meta>}
        {job.workType && <Meta icon={<WorkOutlineIcon fontSize="small" />}>{getJobOptionLabel(WORK_TYPES, job.workType)}</Meta>}
        {job.experienceLevel && (
          <Meta icon={<TrendingUpIcon fontSize="small" />}>{getJobOptionLabel(EXPERIENCE_LEVELS, job.experienceLevel)}</Meta>
        )}
      </Stack>

      {skills.length > 0 && (
        <Stack direction="row" useFlexGap flexWrap="wrap" spacing={0.75} sx={{ mt: 1.5 }}>
          {skills.slice(0, MAX_SKILLS).map((skill) => <Chip key={skill} size="small" variant="outlined" label={skill} />)}
          {skills.length > MAX_SKILLS && <Chip size="small" variant="outlined" label={`+${skills.length - MAX_SKILLS}`} />}
        </Stack>
      )}

      {(posted || deadline || actions) && (
        <Stack
          direction={{ xs: 'column', sm: 'row' }}
          justifyContent="space-between"
          alignItems={{ xs: 'flex-start', sm: 'center' }}
          gap={1}
          sx={{ mt: 1.75, pt: 1.5, borderTop: '1px solid', borderColor: 'divider' }}
        >
          <Typography variant="caption" color="text.secondary">
            {[posted && `Đăng ${posted.toLowerCase()}`, deadline].filter(Boolean).join(' · ')}
          </Typography>
          {actions}
        </Stack>
      )}
      {children}
    </Card>
  );
}
