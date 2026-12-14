import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Box, Container, Typography, Grid, Button, Chip, CircularProgress,
  Paper, IconButton, Dialog, DialogTitle, DialogContent, Tooltip, Alert, Stack,
  LinearProgress,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import RefreshIcon from '@mui/icons-material/Refresh';
import FitnessCenterIcon from '@mui/icons-material/FitnessCenter';
import LocalFireDepartmentIcon from '@mui/icons-material/LocalFireDepartment';
import TimerIcon from '@mui/icons-material/Timer';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';
import AddIcon from '@mui/icons-material/Add';
import LayersIcon from '@mui/icons-material/Layers';
import RestaurantIcon from '@mui/icons-material/Restaurant';
import PersonIcon from '@mui/icons-material/Person';
import WhatshotIcon from '@mui/icons-material/Whatshot';
import LiveStatsCard from './LiveStatsCard';
import ActivityList from './ActivityList';
import ActivityForm from './ActivityForm';
import RagChunkExplorer from './RagChunkExplorer';
import { getLiveStats, getActivities, getMyRecommendations } from '../services/api';

/** Stats and the activity list refresh on this cadence. */
const POLL_MS = 15000;

const Dashboard = () => {
  const navigate = useNavigate();

  const [stats, setStats] = useState(null);
  const [activities, setActivities] = useState([]);
  const [aiOverview, setAiOverview] = useState(null);

  const [loading, setLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [error, setError] = useState(null);
  const [openAddModal, setOpenAddModal] = useState(false);
  const [openRagModal, setOpenRagModal] = useState(false);

  // Guards against a slow response from a previous poll landing after a newer one
  // and overwriting fresher data.
  const requestSeq = useRef(0);

  const refreshLiveData = useCallback(async () => {
    const seq = ++requestSeq.current;
    setIsRefreshing(true);
    try {
      const [statsResult, activitiesResult] = await Promise.allSettled([
        getLiveStats(),
        getActivities(0, 12),
      ]);

      if (seq !== requestSeq.current) return;

      if (statsResult.status === 'fulfilled') {
        setStats(statsResult.value);
        setError(null);
      } else {
        // No silent mock fallback: if the backend is unreachable the user is told,
        // rather than shown invented numbers that look like real progress.
        setError(statsResult.reason?.userMessage ?? 'Could not load your stats.');
      }

      if (activitiesResult.status === 'fulfilled') {
        setActivities(activitiesResult.value.content ?? []);
      }
    } finally {
      if (seq === requestSeq.current) {
        setLoading(false);
        setIsRefreshing(false);
      }
    }
  }, []);

  /**
   * Fetched once on mount and after a new activity, not on the poll timer.
   * Recommendations are produced asynchronously and cost a model call to make, so
   * polling them every few seconds was both pointless and expensive.
   */
  const refreshRecommendations = useCallback(async () => {
    try {
      const recommendations = await getMyRecommendations(0, 1);
      setAiOverview(recommendations?.[0] ?? null);
    } catch {
      setAiOverview(null);
    }
  }, []);

  useEffect(() => {
    refreshLiveData();
    refreshRecommendations();
    const interval = setInterval(refreshLiveData, POLL_MS);
    return () => clearInterval(interval);
  }, [refreshLiveData, refreshRecommendations]);

  const onActivityLogged = async () => {
    setOpenAddModal(false);
    await refreshLiveData();
    // The recommendation is generated off a queue, so give the consumer a moment
    // before asking for it.
    setTimeout(refreshRecommendations, 4000);
  };

  if (loading) {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', py: 10 }}>
        <CircularProgress />
      </Box>
    );
  }

  const goalProgress = stats?.dailyGoalProgress;

  return (
    <Container maxWidth="xl" sx={{ mt: 1, mb: 6 }}>
      <Box display="flex" justifyContent="space-between" alignItems="center" flexWrap="wrap" gap={2} mb={3}>
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 800, background: 'linear-gradient(45deg, #FF6B6B, #FF8E53)', WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent' }}>
            Your dashboard
          </Typography>
          <Typography variant="body2" sx={{ color: '#94a3b8' }}>
            Sessions, energy balance and AI coaching grounded in indexed sports-science sources
          </Typography>
        </Box>

        <Box display="flex" alignItems="center" gap={1.5} flexWrap="wrap">
          <Chip
            label={`Auto-refresh ${POLL_MS / 1000}s`}
            size="small"
            variant="outlined"
            sx={{ color: '#94a3b8', borderColor: 'rgba(255,255,255,0.2)' }}
          />
          <Tooltip title="Refresh now">
            <IconButton onClick={refreshLiveData} color="primary" sx={{ border: '1px solid rgba(255,255,255,0.2)' }}>
              <RefreshIcon className={isRefreshing ? 'spin-animation' : ''} />
            </IconButton>
          </Tooltip>
          <Button variant="outlined" startIcon={<PersonIcon />} onClick={() => navigate('/profile')}
            sx={{ borderRadius: '20px', fontWeight: 600, borderColor: '#475569', color: '#cbd5e1' }}>
            Profile
          </Button>
          <Button variant="outlined" startIcon={<LayersIcon />} onClick={() => setOpenRagModal(true)}
            sx={{ borderRadius: '20px', fontWeight: 600, borderColor: '#38bdf8', color: '#38bdf8' }}>
            Knowledge base
          </Button>
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setOpenAddModal(true)}
            sx={{ borderRadius: '20px', px: 2.5, fontWeight: 700, background: 'linear-gradient(45deg, #2196F3, #21CBF3)' }}>
            Log session
          </Button>
        </Box>
      </Box>

      {error && <Alert severity="warning" sx={{ mb: 3, borderRadius: '12px' }}>{error}</Alert>}

      {/* Daily energy goal. Shown only when the profile carries enough data to
          compute a target, rather than inventing one. */}
      {goalProgress != null && (
        <Paper elevation={0} sx={{ p: 2.5, mb: 3, borderRadius: '16px', background: 'rgba(255,255,255,0.03)', border: '1px solid rgba(255,255,255,0.08)' }}>
          <Box display="flex" justifyContent="space-between" alignItems="baseline" mb={1}>
            <Typography variant="subtitle2" sx={{ color: '#e2e8f0', fontWeight: 700 }}>
              Today: {stats.caloriesBurnedToday} kcal burned
            </Typography>
            <Typography variant="caption" sx={{ color: '#94a3b8' }}>
              {Math.round(goalProgress * 100)}% of your {stats.dailyCalorieGoal} kcal intake target
            </Typography>
          </Box>
          <LinearProgress
            variant="determinate"
            value={Math.min(goalProgress * 100, 100)}
            sx={{ height: 8, borderRadius: 4, backgroundColor: 'rgba(255,255,255,0.08)',
              '& .MuiLinearProgress-bar': { borderRadius: 4, background: 'linear-gradient(90deg, #FF6B6B, #FF8E53)' } }}
          />
        </Paper>
      )}

      {aiOverview && (
        <Alert
          icon={<AutoAwesomeIcon sx={{ color: '#FFD700' }} />}
          severity="info"
          sx={{ mb: 3, borderRadius: '16px', background: 'linear-gradient(135deg, rgba(63,81,181,0.18), rgba(16,185,129,0.18))', border: '1px solid rgba(56,189,248,0.3)', color: '#fff' }}
        >
          <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.5 }}>
            <Typography variant="subtitle2" sx={{ fontWeight: 700, color: '#FFD700' }}>
              AI coach insight
            </Typography>
            {/* The backend reports whether a model or the deterministic fallback
                produced this, so the UI never presents formula output as AI. */}
            <Chip
              size="small"
              label={aiOverview.generatedBy === 'GEMINI_RAG' ? 'Gemini + RAG' : 'Retrieval fallback'}
              sx={{ height: 20, fontSize: 11, background: 'rgba(255,255,255,0.12)', color: '#cbd5e1' }}
            />
            {aiOverview.ragGrounded === false && (
              <Chip size="small" label="ungrounded"
                sx={{ height: 20, fontSize: 11, background: 'rgba(245,158,11,0.2)', color: '#fbbf24' }} />
            )}
          </Stack>
          <Typography variant="body2" sx={{ whiteSpace: 'pre-line' }}>
            {aiOverview.recommendation}
          </Typography>
          {aiOverview.dietGuidance && (
            <Stack direction="row" spacing={1} alignItems="flex-start" sx={{ mt: 1, pt: 1, borderTop: '1px solid rgba(255,255,255,0.1)' }}>
              <RestaurantIcon sx={{ color: '#34d399', fontSize: 18, mt: 0.2 }} />
              <Typography variant="caption" sx={{ color: '#6ee7b7', whiteSpace: 'pre-line' }}>
                {aiOverview.dietGuidance}
              </Typography>
            </Stack>
          )}
        </Alert>
      )}

      <Grid container spacing={3} mb={4}>
        <Grid item xs={12} sm={6} md={3}>
          <LiveStatsCard
            title="CALORIES THIS WEEK"
            value={(stats?.caloriesBurnedThisWeek ?? 0).toLocaleString()}
            unit="kcal"
            icon={<LocalFireDepartmentIcon />}
            color="#FF6B6B"
            subtitle={`${stats?.averageCaloriesPerSession ?? 0} kcal per session average`}
          />
        </Grid>
        <Grid item xs={12} sm={6} md={3}>
          <LiveStatsCard
            title="TOTAL TRAINING TIME"
            value={(stats?.totalDurationMinutes ?? 0).toLocaleString()}
            unit="mins"
            icon={<TimerIcon />}
            color="#4ECDC4"
            subtitle={`${stats?.averageDurationMinutes ?? 0} mins per session average`}
          />
        </Grid>
        <Grid item xs={12} sm={6} md={3}>
          <LiveStatsCard
            title="SESSIONS LOGGED"
            value={stats?.totalWorkouts ?? 0}
            unit="sessions"
            icon={<FitnessCenterIcon />}
            color="#45B7D1"
            subtitle={stats?.breakdownByType?.length
              ? `Most frequent: ${stats.breakdownByType[0].type}`
              : 'No sessions yet'}
          />
        </Grid>
        <Grid item xs={12} sm={6} md={3}>
          <LiveStatsCard
            title="CURRENT STREAK"
            value={stats?.activeStreakDays ?? 0}
            unit="days"
            icon={<WhatshotIcon />}
            color="#96CEB4"
            subtitle={`Longest streak: ${stats?.longestStreakDays ?? 0} days`}
          />
        </Grid>
      </Grid>

      <Paper elevation={0} sx={{ p: 3, borderRadius: '20px', background: 'rgba(255,255,255,0.03)', border: '1px solid rgba(255,255,255,0.08)' }}>
        <Box display="flex" justifyContent="space-between" alignItems="center" mb={2.5}>
          <Typography variant="h6" sx={{ fontWeight: 700 }}>Recent sessions</Typography>
          <Typography variant="caption" sx={{ color: '#94a3b8' }}>
            Tap a session for its AI breakdown
          </Typography>
        </Box>
        <ActivityList activities={activities} />
      </Paper>

      <Dialog open={openAddModal} onClose={() => setOpenAddModal(false)} maxWidth="sm" fullWidth
        PaperProps={{ sx: { borderRadius: '20px', background: '#1a1f36', color: '#fff', p: 1 } }}>
        <DialogTitle sx={{ fontWeight: 700 }}>Log a session</DialogTitle>
        <DialogContent>
          <ActivityForm onLogged={onActivityLogged} />
        </DialogContent>
      </Dialog>

      <RagChunkExplorer open={openRagModal} onClose={() => setOpenRagModal(false)} />
    </Container>
  );
};

export default Dashboard;
