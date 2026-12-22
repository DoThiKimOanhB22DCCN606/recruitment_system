import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Box, Container, Grid, TextField, MenuItem, Card, Typography,
  Pagination, Stack, Button, Tabs, Tab,
} from '@mui/material';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';
import { useSearchParams } from 'react-router-dom';
import { jobApi } from '../../api/jobApi';
import { useAuth } from '../../context/AuthContext';
import JobRecommendations from '../../components/job/JobRecommendations';
import { LoadingState, ErrorState } from '../../components/common/LoadingState';
import JobCard from '../../components/job/JobCard';
import { EMPLOYMENT_TYPES, WORK_TYPES } from '../../utils/jobOptions';

const RECOMMENDED_TAB = 'goi-y';

/** Candidates get a second tab with AI recommendations (?tab=goi-y); everyone else sees only the search. */
export default function JobSearchPage() {
  const { role } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const isCandidate = role === 'CANDIDATE';
  const tab = isCandidate && searchParams.get('tab') === RECOMMENDED_TAB ? RECOMMENDED_TAB : 'all';
  const changeTab = (_, value) => setSearchParams(value === RECOMMENDED_TAB ? { tab: RECOMMENDED_TAB } : {}, { replace: true });

  return (
    <Container maxWidth="lg" disableGutters sx={{ ml: 0, pl: { xs: 0, md: 1.5 }, pb: 3 }}>
      <Typography variant="h5" fontWeight={700} sx={{ mb: isCandidate ? 1 : 2.5 }}>
        Việc làm
      </Typography>
      {isCandidate && (
        <Tabs value={tab} onChange={changeTab} sx={{ mb: 2.5, borderBottom: 1, borderColor: 'divider' }}>
          <Tab value="all" label="Tìm kiếm việc làm" sx={{ textTransform: 'none', fontWeight: 600 }} />
          <Tab
            value={RECOMMENDED_TAB}
            label="Phù hợp với bạn"
            icon={<AutoAwesomeIcon fontSize="small" />}
            iconPosition="start"
            sx={{ textTransform: 'none', fontWeight: 600, minHeight: 48 }}
          />
        </Tabs>
      )}
      {tab === RECOMMENDED_TAB ? <JobRecommendations /> : <JobSearch />}
    </Container>
  );
}

function JobSearch() {
  const [filters, setFilters] = useState({
    keyword: '', location: '', employmentType: '', workType: '', skill: '', sortBy: 'publishedAt', sortOrder: 'desc', page: 0, size: 10,
  });
  const [searchFilters, setSearchFilters] = useState(filters);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ['job-search', searchFilters],
    queryFn: () =>
      jobApi.search({
        ...searchFilters,
        workType: searchFilters.workType || undefined,
        skill: searchFilters.skill || undefined,
        sortBy: searchFilters.sortBy || undefined,
        sortOrder: searchFilters.sortOrder || undefined,
      }),
  });

  const update = (field) => (e) =>
    setFilters((f) => ({ ...f, [field]: e.target.value }));

  const submitSearch = (event) => {
    event.preventDefault();
    const nextFilters = { ...filters, page: 0 };
    if (JSON.stringify(nextFilters) === JSON.stringify(searchFilters)) {
      refetch();
    } else {
      setSearchFilters(nextFilters);
    }
  };

  return (
    <>
      <Card component="form" onSubmit={submitSearch} sx={{ p: { xs: 2, sm: 3 }, mb: 3, borderRadius: 2 }}>
        <Grid container spacing={2}>
          <Grid item xs={12} sm={6} md={4}>
            <TextField
              fullWidth label="Từ khoá (tiêu đề, công ty...)"
              value={filters.keyword} onChange={update('keyword')}
            />
          </Grid>
          <Grid item xs={12} sm={6} md={4}>
            <TextField fullWidth label="Kỹ năng" value={filters.skill} onChange={update('skill')} placeholder="Java, React..." />
          </Grid>
          <Grid item xs={12} sm={6} md={4}>
            <TextField fullWidth label="Địa điểm" value={filters.location} onChange={update('location')} />
          </Grid>
          <Grid item xs={12} sm={6} md={3}>
            <TextField select fullWidth label="Loại hình" value={filters.employmentType} onChange={update('employmentType')}>
              <MenuItem value="">Tất cả</MenuItem>
              {EMPLOYMENT_TYPES.map((type) => <MenuItem key={type.value} value={type.value}>{type.label}</MenuItem>)}
            </TextField>
          </Grid>
          <Grid item xs={12} sm={6} md={3}>
            <TextField select fullWidth label="Hình thức" value={filters.workType} onChange={update('workType')}>
              <MenuItem value="">Tất cả</MenuItem>
              {WORK_TYPES.map((w) => <MenuItem key={w.value} value={w.value}>{w.label}</MenuItem>)}
            </TextField>
          </Grid>
          <Grid item xs={12} sm={6} md={3}>
            <TextField select fullWidth label="Sắp xếp" value={filters.sortBy} onChange={update('sortBy')}>
              <MenuItem value="publishedAt">Mới nhất</MenuItem>
              <MenuItem value="salary">Mức lương</MenuItem>
            </TextField>
          </Grid>
          <Grid item xs={12} sm={6} md={3}>
            <Button fullWidth variant="contained" type="submit" sx={{ minHeight: 56, borderRadius: 2 }}>
              Tìm kiếm
            </Button>
          </Grid>
        </Grid>
      </Card>

      {isLoading && <LoadingState label="Đang tìm kiếm việc làm..." />}
      {isError && <ErrorState />}
      {data && !Array.isArray(data.content) && (
        <ErrorState message="Không thể tải dữ liệu việc làm. Định dạng phản hồi không hợp lệ." />
      )}

      {data && Array.isArray(data.content) && (
        <>
          <Stack spacing={2}>
            {data.totalElements > 0 && (
              <Typography variant="body2" color="text.secondary">
                Tìm thấy <b>{data.totalElements}</b> việc làm
              </Typography>
            )}
            {data.content.map((job) => <JobCard key={job.id} job={job} />)}
            {data.content.length === 0 && (
              <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
                Không tìm thấy việc làm phù hợp.
              </Typography>
            )}
          </Stack>

          <Box sx={{ display: 'flex', justifyContent: 'center', mt: 3 }}>
            <Pagination
              count={data.totalPages || 1}
              page={searchFilters.page + 1}
              onChange={(_, p) => setSearchFilters((f) => ({ ...f, page: p - 1 }))}
            />
          </Box>
        </>
      )}
    </>
  );
}
