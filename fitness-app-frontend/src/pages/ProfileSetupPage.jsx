import { Box, Typography } from '@mui/material';
import Profile from '../components/Profile';

/**
 * Shown once, right after registration (and on later sign-ins until it is done): the body
 * metrics that BMR, TDEE, macro targets and calorie estimates all depend on.
 */
const ProfileSetupPage = () => (
  <Box sx={{ maxWidth: 1000, mx: 'auto' }}>
    <Typography variant="h5" sx={{ color: '#fff', fontWeight: 800, mb: 0.5 }}>
      Complete your profile
    </Typography>
    <Typography variant="body2" sx={{ color: '#94a3b8', mb: 3 }}>
      Date of birth, sex, weight and height turn the app from a workout log into one that computes
      your real energy and macro targets.
    </Typography>
    <Profile setupMode />
  </Box>
);

export default ProfileSetupPage;
