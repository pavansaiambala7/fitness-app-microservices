import { useState } from 'react';
import { Alert, Button, Stack, TextField, Typography } from '@mui/material';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import { useDispatch } from 'react-redux';
import { login } from '../services/api';
import { setCredentials } from '../store/authSlice';
import AuthLayout from './AuthLayout';
import { fieldSx } from './authStyles';

const LoginPage = () => {
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const [form, setForm] = useState({ email: '', password: '' });
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const set = (key) => (e) => setForm((prev) => ({ ...prev, [key]: e.target.value }));

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      const auth = await login(form.email, form.password);
      dispatch(setCredentials(auth));
      // A user who signed up but never finished their profile goes back to it.
      navigate(auth.user?.profileComplete ? '/' : '/profile-setup', { replace: true });
    } catch (err) {
      // The server says "Invalid email or password." for both a wrong password and an
      // unknown email, so the form cannot be used to find out who has an account.
      setError(err.userMessage);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <AuthLayout title="Sign in" subtitle="Track sessions and get coaching grounded in sports-science sources.">
      <Stack component="form" spacing={2} onSubmit={handleSubmit} noValidate>
        {error && <Alert severity="error">{error}</Alert>}
        <TextField
          label="Email"
          type="email"
          autoComplete="email"
          value={form.email}
          onChange={set('email')}
          required
          fullWidth
          sx={fieldSx}
        />
        <TextField
          label="Password"
          type="password"
          autoComplete="current-password"
          value={form.password}
          onChange={set('password')}
          required
          fullWidth
          sx={fieldSx}
        />
        <Button
          type="submit"
          variant="contained"
          size="large"
          disabled={submitting || !form.email || !form.password}
          sx={{ borderRadius: '14px', py: 1.3, fontWeight: 700, background: 'linear-gradient(45deg, #2196F3, #21CBF3)' }}
        >
          {submitting ? 'Signing in…' : 'Sign in'}
        </Button>
        <Typography variant="body2" sx={{ color: '#94a3b8', textAlign: 'center' }}>
          New here?{' '}
          <RouterLink to="/register" style={{ color: '#90caf9' }}>
            Create an account
          </RouterLink>
        </Typography>
      </Stack>
    </AuthLayout>
  );
};

export default LoginPage;
