import { AppBar, Alert, Box, Button, Container, Toolbar, Typography } from '@mui/material';
import { useDispatch, useSelector } from 'react-redux';
import { BrowserRouter as Router, Link as RouterLink, Navigate, Outlet, Route, Routes, useNavigate } from 'react-router-dom';
import { logout, selectIsAuthenticated, selectUser } from './store/authSlice';
import Dashboard from './components/Dashboard';
import ActivityDetail from './components/ActivityDetail';
import Profile from './components/Profile';
import LoginPage from './pages/LoginPage';
import RegisterPage from './pages/RegisterPage';
import ProfileSetupPage from './pages/ProfileSetupPage';

/** Routes for signed-in users only; anyone else is sent to the login page. */
const RequireAuth = () => {
  const authenticated = useSelector(selectIsAuthenticated);
  return authenticated ? <Outlet /> : <Navigate to="/login" replace />;
};

/** Login and register make no sense once signed in. */
const GuestOnly = () => {
  const authenticated = useSelector(selectIsAuthenticated);
  return authenticated ? <Navigate to="/" replace /> : <Outlet />;
};

const Shell = () => {
  const user = useSelector(selectUser);
  const dispatch = useDispatch();
  const navigate = useNavigate();

  const displayName = [user?.firstName, user?.lastName].filter(Boolean).join(' ') || user?.email || 'Athlete';

  const signOut = () => {
    // The token is stateless: signing out means forgetting it. It stays valid until it
    // expires, which is why its lifetime is bounded (24 h by default).
    dispatch(logout());
    navigate('/login', { replace: true });
  };

  return (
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
            component={RouterLink}
            to="/"
            sx={{
              fontWeight: 800,
              textDecoration: 'none',
              background: 'linear-gradient(45deg, #FF6B6B, #FF8E53)',
              WebkitBackgroundClip: 'text',
              WebkitTextFillColor: 'transparent',
            }}
          >
            FITNESS PLATFORM
          </Typography>
          <Box display="flex" alignItems="center" gap={2}>
            <Button component={RouterLink} to="/profile" color="inherit" size="small" sx={{ textTransform: 'none' }}>
              <strong style={{ color: '#e2e8f0' }}>{displayName}</strong>
            </Button>
            <Button variant="outlined" color="inherit" size="small" onClick={signOut} sx={{ borderRadius: '12px' }}>
              Sign out
            </Button>
          </Box>
        </Toolbar>
      </AppBar>

      <Container maxWidth="xl" sx={{ pt: 3, pb: 6 }}>
        {user && !user.profileComplete && (
          <Alert
            severity="info"
            sx={{ mb: 3 }}
            action={
              <Button component={RouterLink} to="/profile-setup" color="inherit" size="small">
                Complete profile
              </Button>
            }
          >
            Add your date of birth, sex, weight and height for personal calorie and macro targets.
          </Alert>
        )}
        <Outlet />
      </Container>
    </Box>
  );
};

function App() {
  return (
    <Router>
      <Routes>
        <Route element={<GuestOnly />}>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
        </Route>
        <Route element={<RequireAuth />}>
          <Route element={<Shell />}>
            <Route path="/" element={<Dashboard />} />
            <Route path="/activities" element={<Dashboard />} />
            <Route path="/activities/:id" element={<ActivityDetail />} />
            <Route path="/profile" element={<Profile />} />
            <Route path="/profile-setup" element={<ProfileSetupPage />} />
          </Route>
        </Route>
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Router>
  );
}

export default App;
