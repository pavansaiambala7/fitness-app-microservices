import { Box, Paper, Typography } from '@mui/material';

/** Shared frame for the sign-in and sign-up pages. */
const AuthLayout = ({ title, subtitle, children }) => (
  <Box
    sx={{
      minHeight: '100vh',
      background: '#0a0e1a',
      display: 'grid',
      placeItems: 'center',
      px: 2,
    }}
  >
    <Paper
      elevation={0}
      sx={{
        width: '100%',
        maxWidth: 420,
        p: 4,
        borderRadius: '20px',
        background: 'rgba(255,255,255,0.03)',
        border: '1px solid rgba(255,255,255,0.08)',
      }}
    >
      <Typography
        variant="h5"
        sx={{
          fontWeight: 800,
          mb: 0.5,
          background: 'linear-gradient(45deg, #FF6B6B, #FF8E53)',
          WebkitBackgroundClip: 'text',
          WebkitTextFillColor: 'transparent',
        }}
      >
        FITNESS PLATFORM
      </Typography>
      <Typography variant="h6" sx={{ color: '#fff', fontWeight: 700 }}>
        {title}
      </Typography>
      <Typography variant="body2" sx={{ color: '#94a3b8', mb: 3 }}>
        {subtitle}
      </Typography>
      {children}
    </Paper>
  </Box>
);

export default AuthLayout;
