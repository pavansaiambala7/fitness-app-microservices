import {
  Box, Button, FormControl, InputLabel, MenuItem, Select, TextField,
  Alert, FormHelperText, Collapse, Typography, IconButton,
} from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import React, { useState } from 'react';
import { addActivity } from '../services/api';

const ACTIVITY_TYPES = [
  { value: 'RUNNING', label: '🏃 Running' },
  { value: 'WALKING', label: '🚶 Walking' },
  { value: 'CYCLING', label: '🚴 Cycling' },
  { value: 'SWIMMING', label: '🏊 Swimming' },
  { value: 'WEIGHT_TRAINING', label: '🏋️ Weight training' },
  { value: 'HIIT', label: '⚡ HIIT' },
  { value: 'CARDIO', label: '❤️ Cardio' },
  { value: 'YOGA', label: '🧘 Yoga' },
  { value: 'STRETCHING', label: '🤸 Stretching' },
  { value: 'OTHER', label: '📋 Other' },
];

const EMPTY = {
  type: 'RUNNING',
  duration: '',
  caloriesBurned: '',
  stepsCount: '',
  averageHeartRate: '',
  distanceKm: '',
};

const fieldSx = {
  mb: 2,
  input: { color: '#fff' },
  label: { color: '#94a3b8' },
  '& .MuiOutlinedInput-notchedOutline': { borderColor: 'rgba(255,255,255,0.2)' },
};

const ActivityForm = ({ onLogged }) => {
  const [activity, setActivity] = useState(EMPTY);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [fieldErrors, setFieldErrors] = useState({});
  const [showOptional, setShowOptional] = useState(false);

  const set = (key) => (e) => {
    setActivity((prev) => ({ ...prev, [key]: e.target.value }));
    setFieldErrors((prev) => ({ ...prev, [key]: undefined }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    setFieldErrors({});

    try {
      // Blank optional fields are sent as null, not 0. Sending 0 calories would be
      // recorded as a real zero-calorie session instead of triggering the MET
      // estimate on the server.
      const toNumber = (v) => (v === '' || v == null ? null : Number(v));

      const payload = {
        type: activity.type,
        duration: toNumber(activity.duration),
        caloriesBurned: toNumber(activity.caloriesBurned),
        stepsCount: toNumber(activity.stepsCount),
        averageHeartRate: toNumber(activity.averageHeartRate),
        distanceKm: toNumber(activity.distanceKm),
        // Server defaults this to now when omitted; sent explicitly so a session
        // logged just before midnight lands on the right day in the client's zone.
        startTime: new Date().toISOString().slice(0, 19),
      };

      await addActivity(payload);
      setActivity(EMPTY);
      // Only notified on success. The old version called the callback in the catch
      // block too, so a failed submit still looked like it had worked.
      onLogged?.();
    } catch (err) {
      setError(err.userMessage);
      setFieldErrors(err.fieldErrors ?? {});
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Box component="form" onSubmit={handleSubmit} sx={{ py: 1 }}>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}

      <FormControl fullWidth sx={{ mb: 2 }} error={Boolean(fieldErrors.type)}>
        <InputLabel sx={{ color: '#94a3b8' }}>Activity type</InputLabel>
        <Select
          value={activity.type}
          label="Activity type"
          onChange={set('type')}
          sx={{ color: '#fff', '.MuiOutlinedInput-notchedOutline': { borderColor: 'rgba(255,255,255,0.2)' } }}
        >
          {ACTIVITY_TYPES.map((t) => (
            <MenuItem key={t.value} value={t.value}>{t.label}</MenuItem>
          ))}
        </Select>
        {fieldErrors.type && <FormHelperText>{fieldErrors.type}</FormHelperText>}
      </FormControl>

      <TextField
        fullWidth required type="number" label="Duration (minutes)"
        value={activity.duration} onChange={set('duration')}
        error={Boolean(fieldErrors.duration)} helperText={fieldErrors.duration}
        inputProps={{ min: 1, max: 1440 }}
        sx={fieldSx}
      />

      <TextField
        fullWidth type="number" label="Calories burned (optional)"
        value={activity.caloriesBurned} onChange={set('caloriesBurned')}
        error={Boolean(fieldErrors.caloriesBurned)}
        helperText={fieldErrors.caloriesBurned
          || 'Leave blank and it will be estimated from MET, your bodyweight and the duration'}
        inputProps={{ min: 0 }}
        sx={fieldSx}
      />

      <Box display="flex" alignItems="center" sx={{ mb: 1, cursor: 'pointer' }}
        onClick={() => setShowOptional((v) => !v)}>
        <Typography variant="caption" sx={{ color: '#38bdf8', fontWeight: 600 }}>
          More detail (improves the AI analysis)
        </Typography>
        <IconButton size="small" sx={{ color: '#38bdf8', transform: showOptional ? 'rotate(180deg)' : 'none' }}>
          <ExpandMoreIcon fontSize="small" />
        </IconButton>
      </Box>

      <Collapse in={showOptional}>
        <TextField
          fullWidth type="number" label="Average heart rate (bpm)"
          value={activity.averageHeartRate} onChange={set('averageHeartRate')}
          error={Boolean(fieldErrors.averageHeartRate)}
          helperText={fieldErrors.averageHeartRate || 'Used to derive session intensity'}
          inputProps={{ min: 30, max: 230 }}
          sx={fieldSx}
        />
        <TextField
          fullWidth type="number" label="Distance (km)"
          value={activity.distanceKm} onChange={set('distanceKm')}
          error={Boolean(fieldErrors.distanceKm)} helperText={fieldErrors.distanceKm}
          inputProps={{ min: 0, step: 0.1 }}
          sx={fieldSx}
        />
        <TextField
          fullWidth type="number" label="Steps"
          value={activity.stepsCount} onChange={set('stepsCount')}
          error={Boolean(fieldErrors.stepsCount)} helperText={fieldErrors.stepsCount}
          inputProps={{ min: 0 }}
          sx={fieldSx}
        />
      </Collapse>

      <Button
        type="submit" variant="contained" fullWidth size="large" disabled={submitting}
        sx={{ mt: 1, py: 1.4, borderRadius: '12px', fontWeight: 700,
          background: 'linear-gradient(45deg, #FF6B6B, #FF8E53)' }}
      >
        {submitting ? 'Saving...' : 'Log session'}
      </Button>
    </Box>
  );
};

export default ActivityForm;
