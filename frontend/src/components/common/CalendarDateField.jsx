import React from 'react';
import { Box, InputAdornment, TextField } from '@mui/material';
import CalendarTodayOutlinedIcon from '@mui/icons-material/CalendarTodayOutlined';
import AccessTimeIcon from '@mui/icons-material/AccessTime';
import { datePlaceholder, dateTimePlaceholder, formatDateInput, formatDateTimeInput, parseDateInput, parseDateTimeInput } from '../../utils/dates';

const pickers = {
  date: { placeholder: datePlaceholder, parse: parseDateInput, format: formatDateInput },
  'datetime-local': { placeholder: dateTimePlaceholder, parse: parseDateTimeInput, format: formatDateTimeInput },
  time: { placeholder: 'hh:mm', parse: (value) => /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(value) ? value : '', format: (value) => value },
};

export default function CalendarDateField({ label, value, onValueChange, pickerType = 'date', disabled, ...props }) {
  const picker = pickers[pickerType];
  const PickerIcon = pickerType === 'time' ? AccessTimeIcon : CalendarTodayOutlinedIcon;
  return (
    <TextField
      {...props}
      label={label}
      value={value}
      disabled={disabled}
      onChange={(event) => onValueChange(event.target.value)}
      placeholder={picker.placeholder}
      fullWidth
      InputLabelProps={{ shrink: true }}
      InputProps={{
        endAdornment: (
          <InputAdornment position="end">
            <Box sx={{ position: 'relative', display: 'grid', placeItems: 'center', width: 32, height: 32,
              color: 'text.secondary', borderRadius: 1, '&:focus-within': { outline: '2px solid', outlineColor: 'primary.main' } }}>
              <PickerIcon fontSize="small" />
              <Box
                component="input"
                type={pickerType}
                disabled={disabled}
                aria-label={`Mở bộ chọn ${label.toLowerCase()}`}
                value={picker.parse(value) || ''}
                onChange={(event) => onValueChange(picker.format(event.target.value))}
                onClick={(event) => event.currentTarget.showPicker?.()}
                onKeyDown={(event) => {
                  if ((event.key === 'Enter' || event.key === ' ') && event.currentTarget.showPicker) {
                    event.preventDefault();
                    event.currentTarget.showPicker();
                  }
                }}
                sx={{ position: 'absolute', inset: 0, width: '100%', height: '100%', opacity: 0, cursor: 'pointer',
                  '&::-webkit-calendar-picker-indicator': { position: 'absolute', inset: 0, width: '100%', height: '100%', cursor: 'pointer' } }}
              />
            </Box>
          </InputAdornment>
        ),
      }}
    />
  );
}
