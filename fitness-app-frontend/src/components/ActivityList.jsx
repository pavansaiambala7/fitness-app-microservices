import React from 'react';
import { Card, CardContent, Typography, Box, Grid, Chip, Tooltip } from '@mui/material';
import { useNavigate } from 'react-router-dom';
import LocalFireDepartmentIcon from '@mui/icons-material/LocalFireDepartment';
import TimerIcon from '@mui/icons-material/Timer';
import ArrowForwardIosIcon from '@mui/icons-material/ArrowForwardIos';
import FavoriteIcon from '@mui/icons-material/Favorite';

const EMOJI = {
  RUNNING: '🏃',
  WALKING: '🚶',
  CYCLING: '🚴',
  SWIMMING: '🏊',
  WEIGHT_TRAINING: '🏋️',
  HIIT: '⚡',
  CARDIO: '❤️',
  YOGA: '🧘',
  STRETCHING: '🤸',
  OTHER: '📋',
};

const INTENSITY_COLOR = {
  LOW: '#38bdf8',
  MODERATE: '#fbbf24',
  HIGH: '#f87171',
};

const formatWhen = (iso) => {
  if (!iso) return '';
  const date = new Date(iso);
  const today = new Date();
  const isToday = date.toDateString() === today.toDateString();
  const time = date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  return isToday ? `Today ${time}` : `${date.toLocaleDateString()} ${time}`;
};

/**
 * Presentational only. The parent owns fetching and polling, so the list and the
 * stat cards above it are always rendered from the same snapshot - previously each
 * ran its own five-second timer and they drifted out of sync.
 */
const ActivityList = ({ activities = [] }) => {
  const navigate = useNavigate();

  if (activities.length === 0) {
    return (
      <Typography variant="body2" sx={{ color: '#94a3b8', textAlign: 'center', py: 5 }}>
        No sessions logged yet. Use “Log session” to add your first one.
      </Typography>
    );
  }

  return (
    <Grid container spacing={2.5}>
      {activities.map((activity) => (
        <Grid item xs={12} sm={6} md={4} key={activity.id}>
          <Card
            onClick={() => navigate(`/activities/${activity.id}`)}
            sx={{
              cursor: 'pointer',
              borderRadius: '16px',
              background: 'linear-gradient(135deg, rgba(255,255,255,0.06), rgba(255,255,255,0.02))',
              border: '1px solid rgba(255,255,255,0.1)',
              transition: 'all 0.25s ease',
              '&:hover': {
                transform: 'translateY(-3px)',
                border: '1px solid rgba(33, 203, 243, 0.4)',
                boxShadow: '0 8px 24px rgba(0,0,0,0.3)',
              },
            }}
          >
            <CardContent sx={{ p: 2.5 }}>
              <Box display="flex" justifyContent="space-between" alignItems="center" mb={1.5}>
                <Chip
                  label={`${EMOJI[activity.type] ?? EMOJI.OTHER} ${activity.type}`}
                  size="small"
                  sx={{
                    fontWeight: 700,
                    backgroundColor: 'rgba(255, 107, 107, 0.15)',
                    color: '#FF6B6B',
                    borderRadius: '10px',
                  }}
                />
                <ArrowForwardIosIcon sx={{ fontSize: 13, color: 'rgba(255,255,255,0.4)' }} />
              </Box>

              <Typography variant="caption" sx={{ color: '#64748b', display: 'block', mb: 1.5 }}>
                {formatWhen(activity.startTime)}
              </Typography>

              <Box display="flex" justifyContent="space-between" alignItems="center">
                <Box display="flex" alignItems="center" gap={0.7}>
                  <TimerIcon sx={{ fontSize: 17, color: '#4ECDC4' }} />
                  <Typography variant="body2" sx={{ color: '#cbd5e1' }}>
                    {activity.duration} min
                  </Typography>
                </Box>

                {activity.averageHeartRate && (
                  <Box display="flex" alignItems="center" gap={0.7}>
                    <FavoriteIcon sx={{ fontSize: 15, color: '#f87171' }} />
                    <Typography variant="body2" sx={{ color: '#cbd5e1' }}>
                      {activity.averageHeartRate}
                    </Typography>
                  </Box>
                )}

                <Box display="flex" alignItems="center" gap={0.7}>
                  <LocalFireDepartmentIcon sx={{ fontSize: 17, color: '#FF6B6B' }} />
                  {/* Estimated figures are marked, so a MET estimate is never mistaken
                      for something the user's device actually measured. */}
                  <Tooltip title={activity.caloriesEstimated
                    ? 'Estimated from MET, bodyweight and duration'
                    : 'As reported'}>
                    <Typography variant="body2" sx={{ fontWeight: 700, color: '#fff' }}>
                      {activity.caloriesBurned} kcal{activity.caloriesEstimated ? '*' : ''}
                    </Typography>
                  </Tooltip>
                </Box>
              </Box>

              {activity.intensity && (
                <Chip
                  label={activity.intensity}
                  size="small"
                  sx={{
                    mt: 1.5,
                    height: 20,
                    fontSize: 11,
                    fontWeight: 700,
                    color: INTENSITY_COLOR[activity.intensity] ?? '#94a3b8',
                    background: 'rgba(255,255,255,0.06)',
                  }}
                />
              )}
            </CardContent>
          </Card>
        </Grid>
      ))}
    </Grid>
  );
};

export default ActivityList;
