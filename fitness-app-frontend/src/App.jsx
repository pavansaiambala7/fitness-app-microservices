import { Box, Button, Typography, Container, AppBar, Toolbar, CircularProgress, Alert } from '@mui/material';
import { useContext, useEffect } from 'react';
import { AuthContext } from 'react-oauth2-code-pkce';
import { useDispatch } from 'react-redux';
import { BrowserRouter as Router, Navigate, Route, Routes } from 'react-router-dom';
import { setCredentials, logout } from './store/authSlice';
import Dashboard from './components/Dashboard';
import ActivityDetail from './components/ActivityDetail';
import Profile from './components/Profile';

function App() {
  const { token, tokenData, logIn, logOut, error: authError } = useContext(AuthContext) ?? {};
  const dispatch = useDispatch();

  useEffect(() => {
    if (token && tokenData) {
      // The Keycloak `sub` claim inside tokenData becomes the user id. The old code
      // then overwrote it with a hardcoded 'user-101', so every signed-in user shared
      // one account's activities and stats.
      dispatch(setCredentials({ token, user: tokenData }));
    } else {
      dispatch(logout());
    }
  }, [token, tokenData, dispatch]);

  // No fake "demo-token" fallback: the gateway validates every bearer token against
  // Keycloak, so a placeholder only produced 401s that the UI then hid.
  if (!token) {
    return (
      <Box
        sx={{
          minHeight: '100vh',
          background: '#0a0e1a',
          color: '#fff',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <Box sx={{ textAlign: 'center', maxWidth: 420, px: 3 }}>
          <Typography
            variant="h4"
            sx={{
              fontWeight: 800,
              mb: 1,
              background: 'linear-gradient(45deg, #FF6B6B, #FF8E53)',
              WebkitBackgroundClip: 'text',
              WebkitTextFillColor: 'transparent',
            }}
          >
            FITNESS PLATFORM
          </Typography>
          <Typography variant="body2" sx={{ color: '#94a3b8', mb: 3 }}>
            Sign in to track sessions and get AI coaching grounded in sports-science sources.
          </Typography>
          {authError && (
            <Alert severity="error" sx={{ mb: 2, textAlign: 'left' }}>
              {String(authError)}
            </Alert>
          )}
          <Button
            variant="contained"
            size="large"
            onClick={() => logIn?.()}
            sx={{
              borderRadius: '14px',
              px: 4,
              py: 1.4,
              fontWeight: 700,
              background: 'linear-gradient(45deg, #2196F3, #21CBF3)',
            }}
          >
            Sign in with Keycloak
          </Button>
        </Box>
      </Box>
    );
  }

  if (!tokenData) {
    return (
      <Box sx={{ minHeight: '100vh', background: '#0a0e1a', display: 'grid', placeItems: 'center' }}>
        <CircularProgress />
      </Box>
    );
  }

  const displayName =
    [tokenData.given_name, tokenData.family_name].filter(Boolean).join(' ') ||
    tokenData.preferred_username ||
    tokenData.email ||
    'Athlete';

  return (
    <Router>
      <Box sx={{ minHeight: '100vh', background: '#0a0e1a', color: '#fff' }}>
        <AppBar
          position="static"
          sx={{
            background: 'rgba(15, 23, 42, 0.8)',
            backdropFilter: 'blur(10px)',
            borderBottom: '1px solid rgba(255,255,255,0.08)',
          }}
        >
          <Toolbar sx={{ justifyContent: 'space-between' }}>
            <Typography
              variant="h6"
              sx={{
                fontWeight: 800,
                background: 'linear-gradient(45deg, #FF6B6B, #FF8E53)',
                WebkitBackgroundClip: 'text',
                WebkitTextFillColor: 'transparent',
              }}
            >
              FITNESS PLATFORM
            </Typography>

            <Box display="flex" alignItems="center" gap={2}>
              <Typography variant="body2" sx={{ color: '#94a3b8' }}>
                <strong style={{ color: '#e2e8f0' }}>{displayName}</strong>
              </Typography>
              <Button
                variant="outlined"
                color="inherit"
                size="small"
                onClick={() => logOut?.()}
                sx={{ borderRadius: '12px' }}
              >
                Sign out
              </Button>
            </Box>
          </Toolbar>
        </AppBar>

        <Container maxWidth="xl" sx={{ pt: 3, pb: 6 }}>
          <Routes>
            <Route path="/" element={<Dashboard />} />
            <Route path="/activities" element={<Dashboard />} />
            <Route path="/activities/:id" element={<ActivityDetail />} />
            <Route path="/profile" element={<Profile />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </Container>
      </Box>
    </Router>
  );
}

export default App;
