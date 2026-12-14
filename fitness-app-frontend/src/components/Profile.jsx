import React, { useEffect, useState } from 'react';
import {
  Box, Paper, Typography, Grid, TextField, MenuItem, Button, Alert,
  CircularProgress, Divider, Chip, Stack,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { useDispatch } from 'react-redux';
import { getMyProfile, updateMyProfile } from '../services/api';
import { updateUser } from '../store/authSlice';

const GENDERS = ['MALE', 'FEMALE', 'OTHER'];

const ACTIVITY_LEVELS = [
  { value: 'SEDENTARY', label: 'Sedentary - desk job, little exercise' },
  { value: 'LIGHTLY_ACTIVE', label: 'Lightly active - 1-3 sessions a week' },
  { value: 'MODERATELY_ACTIVE', label: 'Moderately active - 3-5 sessions a week' },
  { value: 'VERY_ACTIVE', label: 'Very active - 6-7 sessions a week' },
  { value: 'EXTRA_ACTIVE', label: 'Extra active - physical job or 2x daily' },
];

const GOALS = [
  { value: 'WEIGHT_LOSS', label: 'Weight loss' },
  { value: 'MAINTENANCE', label: 'Maintenance' },
  { value: 'MUSCLE_GAIN', label: 'Muscle gain' },
  { value: 'ENDURANCE', label: 'Endurance' },
  { value: 'RECOMPOSITION', label: 'Body recomposition' },
];

const fieldSx = {
  input: { color: '#fff' },
  label: { color: '#94a3b8' },
  '& .MuiOutlinedInput-notchedOutline': { borderColor: 'rgba(255,255,255,0.2)' },
  '& .MuiSelect-select': { color: '#fff' },
};

/**
 * Body-metric profile. These inputs are what turn the app from a workout log into
 * something that can compute real targets: BMR and TDEE need weight, height, age
 * and sex, and calorie estimates for a session need bodyweight.
 */
const Profile = ({ setupMode = false }) => {
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const [form, setForm] = useState(null);
  const [targets, setTargets] = useState(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const [fieldErrors, setFieldErrors] = useState({});
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    let cancelled = false;
    getMyProfile()
      .then((profile) => {
        if (cancelled) return;
        setForm({
          firstName: profile.firstName ?? '',
          lastName: profile.lastName ?? '',
          dateOfBirth: profile.dateOfBirth ?? '',
          gender: profile.gender ?? '',
          weightKg: profile.weightKg ?? '',
          heightCm: profile.heightCm ?? '',
          activityLevel: profile.activityLevel ?? 'MODERATELY_ACTIVE',
          fitnessGoal: profile.fitnessGoal ?? 'MAINTENANCE',
          dailyStepGoal: profile.dailyStepGoal ?? '',
        });
        setTargets(profile.nutritionTargets ?? null);
      })
      .catch((err) => !cancelled && setError(err.userMessage))
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, []);

  const handleChange = (key) => (e) => {
    setForm((prev) => ({ ...prev, [key]: e.target.value }));
    setSaved(false);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    setFieldErrors({});
    try {
      // Empty strings must become null, not "", or server-side validation rejects
      // the whole payload for fields the user simply left blank.
      const payload = Object.fromEntries(
        Object.entries(form).map(([k, v]) => [k, v === '' ? null : v]),
      );
      if (payload.weightKg != null) payload.weightKg = Number(payload.weightKg);
      if (payload.heightCm != null) payload.heightCm = Number(payload.heightCm);
      if (payload.dailyStepGoal != null) payload.dailyStepGoal = Number(payload.dailyStepGoal);

      const updated = await updateMyProfile(payload);
      setTargets(updated.nutritionTargets ?? null);
      setSaved(true);
      // Keep the signed-in user in the store current (profileComplete, name).
      dispatch(updateUser(updated));
      if (setupMode && updated.profileComplete) {
        navigate('/', { replace: true });
      }
    } catch (err) {
      setError(err.userMessage);
      setFieldErrors(err.fieldErrors ?? {});
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', py: 8 }}>
        <CircularProgress />
      </Box>
    );
  }

  return (
    <Box sx={{ maxWidth: 1000, mx: 'auto' }}>
      {!setupMode && (
        <Button startIcon={<ArrowBackIcon />} onClick={() => navigate('/')} sx={{ mb: 2, color: '#90caf9' }}>
          Back to dashboard
        </Button>
      )}

      <Grid container spacing={3}>
        <Grid item xs={12} md={7}>
          <Paper
            component="form"
            onSubmit={handleSubmit}
            elevation={0}
            sx={{
              p: 3,
              borderRadius: '20px',
              background: 'rgba(255,255,255,0.03)',
              border: '1px solid rgba(255,255,255,0.08)',
            }}
          >
            <Typography variant="h6" sx={{ fontWeight: 700, color: '#fff', mb: 0.5 }}>
              Your profile
            </Typography>
            <Typography variant="caption" sx={{ color: '#94a3b8' }}>
              Used to compute your energy and macro targets, and to estimate calories for
              sessions where you do not enter a figure.
            </Typography>

            {error && <Alert severity="error" sx={{ mt: 2 }}>{error}</Alert>}
            {saved && <Alert severity="success" sx={{ mt: 2 }}>Profile saved.</Alert>}

            <Grid container spacing={2} sx={{ mt: 2 }}>
              <Grid item xs={12} sm={6}>
                <TextField fullWidth label="First name" value={form.firstName}
                  onChange={handleChange('firstName')} sx={fieldSx} />
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField fullWidth label="Last name" value={form.lastName}
                  onChange={handleChange('lastName')} sx={fieldSx} />
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField fullWidth type="date" label="Date of birth"
                  InputLabelProps={{ shrink: true }} value={form.dateOfBirth}
                  onChange={handleChange('dateOfBirth')}
                  error={Boolean(fieldErrors.dateOfBirth)} helperText={fieldErrors.dateOfBirth}
                  sx={fieldSx} />
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField select fullWidth label="Sex" value={form.gender}
                  onChange={handleChange('gender')} sx={fieldSx}
                  helperText="Used by the Mifflin-St Jeor BMR equation">
                  {GENDERS.map((g) => <MenuItem key={g} value={g}>{g}</MenuItem>)}
                </TextField>
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField fullWidth type="number" label="Weight (kg)" value={form.weightKg}
                  onChange={handleChange('weightKg')}
                  error={Boolean(fieldErrors.weightKg)} helperText={fieldErrors.weightKg}
                  sx={fieldSx} />
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField fullWidth type="number" label="Height (cm)" value={form.heightCm}
                  onChange={handleChange('heightCm')}
                  error={Boolean(fieldErrors.heightCm)} helperText={fieldErrors.heightCm}
                  sx={fieldSx} />
              </Grid>
              <Grid item xs={12}>
                <TextField select fullWidth label="Baseline activity level" value={form.activityLevel}
                  onChange={handleChange('activityLevel')} sx={fieldSx}>
                  {ACTIVITY_LEVELS.map((a) => (
                    <MenuItem key={a.value} value={a.value}>{a.label}</MenuItem>
                  ))}
                </TextField>
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField select fullWidth label="Goal" value={form.fitnessGoal}
                  onChange={handleChange('fitnessGoal')} sx={fieldSx}>
                  {GOALS.map((g) => <MenuItem key={g.value} value={g.value}>{g.label}</MenuItem>)}
                </TextField>
              </Grid>
              <Grid item xs={12} sm={6}>
                <TextField fullWidth type="number" label="Daily step goal" value={form.dailyStepGoal}
                  onChange={handleChange('dailyStepGoal')}
                  error={Boolean(fieldErrors.dailyStepGoal)} helperText={fieldErrors.dailyStepGoal}
                  sx={fieldSx} />
              </Grid>
            </Grid>

            <Button type="submit" variant="contained" disabled={saving} fullWidth
              sx={{ mt: 3, py: 1.3, borderRadius: '12px', fontWeight: 700,
                background: 'linear-gradient(45deg, #2196F3, #21CBF3)' }}>
              {saving ? 'Saving...' : setupMode ? 'Save and continue' : 'Save profile'}
            </Button>
          </Paper>
        </Grid>

        <Grid item xs={12} md={5}>
          <Paper elevation={0} sx={{ p: 3, borderRadius: '20px',
            background: 'rgba(56,189,248,0.06)', border: '1px solid rgba(56,189,248,0.25)' }}>
            <Typography variant="h6" sx={{ fontWeight: 700, color: '#fff', mb: 2 }}>
              Your daily targets
            </Typography>

            {!targets?.bmrKcal ? (
              <Alert severity="info">
                Add your weight, height, date of birth and sex to see computed energy and
                macro targets.
              </Alert>
            ) : (
              <Stack spacing={1.5}>
                <Metric label="BMR (at rest)" value={`${targets.bmrKcal} kcal`} />
                <Metric label="TDEE (with activity)" value={`${targets.tdeeKcal} kcal`} />
                <Divider sx={{ borderColor: 'rgba(255,255,255,0.1)' }} />
                <Metric label="Daily calorie target" value={`${targets.dailyCalorieGoal} kcal`} highlight />
                {targets.calorieGoalOverridden && (
                  <Chip size="small" label="Manually overridden"
                    sx={{ alignSelf: 'flex-start', background: 'rgba(245,158,11,0.2)', color: '#fbbf24' }} />
                )}
                <Divider sx={{ borderColor: 'rgba(255,255,255,0.1)' }} />
                <Metric label="Protein" value={`${targets.proteinGrams} g`} />
                <Metric label="Carbohydrate" value={`${targets.carbsGrams} g`} />
                <Metric label="Fat" value={`${targets.fatsGrams} g`} />
                {targets.waterMl && <Metric label="Fluid (baseline)" value={`${targets.waterMl} ml`} />}
                {targets.bmi && (
                  <Metric label="BMI" value={`${targets.bmi} (${targets.bmiCategory})`} />
                )}
              </Stack>
            )}
          </Paper>
        </Grid>
      </Grid>
    </Box>
  );
};

const Metric = ({ label, value, highlight }) => (
  <Box display="flex" justifyContent="space-between" alignItems="baseline">
    <Typography variant="body2" sx={{ color: '#94a3b8' }}>{label}</Typography>
    <Typography variant={highlight ? 'h6' : 'body1'}
      sx={{ fontWeight: highlight ? 800 : 600, color: highlight ? '#38bdf8' : '#e2e8f0' }}>
      {value}
    </Typography>
  </Box>
);

export default Profile;
