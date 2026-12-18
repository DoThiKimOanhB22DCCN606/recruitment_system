import React from 'react';
import { Button, Paper, Stack } from '@mui/material';
import CalendarDateField from '../common/CalendarDateField';

export default function InterviewTimeSlots({ slots, onChange, onAdd, onRemove }) {
  return (
    <Stack spacing={2}>
      {slots.map((slot, index) => (
        <Paper key={index} variant="outlined" sx={{ p: 2 }}>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} alignItems="center">
            <CalendarDateField label={`Ngày - Khung ${index + 1}`} required value={slot.date}
              onValueChange={(value) => onChange(index, 'date', value)} />
            <CalendarDateField label="Từ" pickerType="time" required value={slot.startTime}
              onValueChange={(value) => onChange(index, 'startTime', value)} />
            <CalendarDateField label="Đến" pickerType="time" required value={slot.endTime}
              onValueChange={(value) => onChange(index, 'endTime', value)} />
            {onRemove && <Button color="error" disabled={slots.length === 1} onClick={() => onRemove(index)}>Xóa</Button>}
          </Stack>
        </Paper>
      ))}
      {onAdd && <Button variant="outlined" onClick={onAdd} disabled={slots.length >= 10} sx={{ alignSelf: 'flex-start' }}>
        + Thêm khung giờ
      </Button>}
    </Stack>
  );
}
