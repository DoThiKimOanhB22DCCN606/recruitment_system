import { Alert, Autocomplete, Box, Button, TextField, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { atsApi } from '../../api/atsApi';
import { jobApi } from '../../api/jobApi';
import { useAuth } from '../../context/AuthContext';

async function loadEligibleApplications(stageName) {
  const first = await jobApi.listForEmployer({ page: 0, size: 50 });
  const jobs = [...first.content];
  for (let page = 1; page < first.totalPages; page += 1) {
    const next = await jobApi.listForEmployer({ page, size: 50 });
    jobs.push(...next.content);
  }

  const applications = [];
  // Limit concurrent board requests when the employer has many jobs.
  for (let offset = 0; offset < jobs.length; offset += 5) {
    const batch = await Promise.all(jobs.slice(offset, offset + 5).map(async (job) => {
      const board = await atsApi.getBoard(job.id);
      const stage = board.find((column) => column.name.toLowerCase() === stageName);
      if (!stage) return [];

      const items = [...stage.applications];
      for (let page = 1; stage.hasMore && items.length < stage.total; page += 1) {
        const next = await atsApi.getStageApplications(job.id, stage.id, page);
        items.push(...next.content);
        if (page + 1 >= next.totalPages) break;
      }
      return items.filter((item) => item.status === 'ACTIVE').map((item) => ({
        ...item,
        jobTitle: job.title,
      }));
    }));
    applications.push(...batch.flat());
  }
  return [...new Map(applications.map((item) => [item.id, item])).values()];
}

export function useEligibleApplications(stageName, enabled = true) {
  const { user } = useAuth();
  return useQuery({
    queryKey: ['eligible-applications', user?.userId, user?.tenantId, stageName],
    queryFn: () => loadEligibleApplications(stageName),
    enabled,
    staleTime: 0,
  });
}

export default function EligibleApplicationPicker({ query, value, onChange, stageLabel, disabled, optionNote }) {
  const options = query.data ?? [];
  const emptyMessage = `Chưa có hồ sơ đang ở giai đoạn ${stageLabel}.`;
  const optionLabel = (item) =>
    `${item.candidateName || item.candidateEmail || 'Ứng viên chưa có tên'} — ${item.jobTitle}`;
  const renderOption = optionNote
    ? (props, item) => {
      const { key, ...rest } = props;
      const note = optionNote(item);
      return (
        <li key={key} {...rest}>
          <Box sx={{ display: 'flex', width: '100%', justifyContent: 'space-between', gap: 2 }}>
            <span>{optionLabel(item)}</span>
            {note && <Typography variant="caption" color="text.secondary" sx={{ whiteSpace: 'nowrap' }}>{note}</Typography>}
          </Box>
        </li>
      );
    }
    : undefined;

  return (
    <>
      {query.isError && (
        <Alert severity="error" action={
          <Button color="inherit" onClick={() => query.refetch()}>Thử lại</Button>
        }>
          Không thể tải danh sách ứng viên.
        </Alert>
      )}
      <Autocomplete
        options={options}
        value={value ?? null}
        onChange={(_, item) => onChange(item?.id ?? '')}
        getOptionLabel={optionLabel}
        renderOption={renderOption}
        getOptionKey={(item) => item.id}
        isOptionEqualToValue={(option, item) => option.id === item.id}
        loading={query.isPending}
        loadingText="Đang tải danh sách ứng viên…"
        noOptionsText={options.length === 0 ? emptyMessage : 'Không tìm thấy ứng viên phù hợp.'}
        disabled={disabled || query.isError}
        renderInput={(params) => (
          <TextField
            {...params}
            label="Chọn ứng viên"
            required
            helperText={query.isSuccess && options.length === 0
              ? emptyMessage
              : `Chọn hồ sơ đang ở giai đoạn ${stageLabel}.`}
          />
        )}
      />
    </>
  );
}
