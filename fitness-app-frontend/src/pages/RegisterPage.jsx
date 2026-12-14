import { useState } from 'react';
import { Alert, Button, Stack, TextField, Typography } from '@mui/material';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import { useDispatch } from 'react-redux';
import { register } from '../services/api';
import { setCredentials } from '../store/authSlice';
import AuthLayout from './AuthLayout';
import { fieldSx } from './authStyles';

const RegisterPage = () => {
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', password: '', confirm: '' });
  const [error, setError] = useState(null);
  const [fieldErrors, setFieldErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);

  const set = (key) => (e) => setForm((prev) => ({ ...prev, [key]: e.target.value }));
  const mismatch = form.confirm.length > 0 && form.confirm !== form.password;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (mismatch) return;
    setSubmitting(true);
    setError(null);
    setFieldErrors({});
    try {
      const auth = await register({
        email: form.email,
        password: form.password,
        firstName: form.firstName || null,
        lastName: form.lastName || null,
      });
      // Registration signs the user in; the next step is the body-metric profile.
      dispatch(setCredentials(auth));
      navigate('/profile-setup', { replace: true });
    } catch (err) {
      setError(err.userMessage);
      setFieldErrors(err.fieldErrors ?? {});
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <AuthLayout title="Create your account" subtitle="Next, a short profile so your targets are personal.">
      <Stack component="form" spacing={2} onSubmit={handleSubmit} noValidate>
        {error && <Alert severity="error">{error}</Alert>}
        <Stack direction="row" spacing={2}>
          <TextField label="First name" value={form.firstName} onChange={set('firstName')} fullWidth sx={fieldSx}
                     error={Boolean(fieldErrors.firstName)} helperText={fieldErrors.firstName} />
          <TextField label="Last name" value={form.lastName} onChange={set('lastName')} fullWidth sx={fieldSx}
                     error={Boolean(fieldErrors.lastName)} helperText={fieldErrors.lastName} />
        </Stack>
        <TextField label="Email" type="email" autoComplete="email" value={form.email} onChange={set('email')}
                   required fullWidth sx={fieldSx}
                   error={Boolean(fieldErrors.email)} helperText={fieldErrors.email} />
        <TextField label="Password" type="password" autoComplete="new-password" value={form.password}
                   onChange={set('password')} required fullWidth sx={fieldSx}
                   error={Boolean(fieldErrors.password)}
                   helperText={fieldErrors.password || '8 to 72 characters, with a letter and a digit'} />
        <TextField label="Confirm password" type="password" autoComplete="new-password" value={form.confirm}
                   onChange={set('confirm')} required fullWidth sx={fieldSx}
                   error={mismatch} helperText={mismatch ? 'Passwords do not match' : ' '} />
        <Button
          type="submit"
          variant="contained"
          size="large"
          disabled={submitting || mismatch || !form.email || !form.password}
          sx={{ borderRadius: '14px', py: 1.3, fontWeight: 700, background: 'linear-gradient(45deg, #2196F3, #21CBF3)' }}
        >
          {submitting ? 'Creating account…' : 'Create account'}
        </Button>
        <Typography variant="body2" sx={{ color: '#94a3b8', textAlign: 'center' }}>
          Already registered?{' '}
          <RouterLink to="/login" style={{ color: '#90caf9' }}>
            Sign in
          </RouterLink>
        </Typography>
      </Stack>
    </AuthLayout>
  );
};

export default RegisterPage;
