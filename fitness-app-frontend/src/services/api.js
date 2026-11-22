import axios from 'axios';

const API_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

/**
 * Two clients, because a stats poll and an AI generation call have nothing in
 * common latency-wise. The old single client used a 3.5s timeout for everything,
 * so every recommendation request timed out and silently fell back to canned
 * text - which is why the "AI" output in the UI was always the same paragraph.
 */
const createClient = (timeout) => {
  const client = axios.create({ baseURL: API_URL, timeout });

  client.interceptors.request.use((config) => {
    let token = null;
    try {
      token = localStorage.getItem('token');
    } catch {
      /* storage unavailable */
    }
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    // X-User-ID is deliberately NOT sent. The gateway derives it from the verified
    // JWT and overwrites anything inbound; sending it here would be ignored at best
    // and is an impersonation attempt at worst.
    return config;
  });

  client.interceptors.response.use(
    (response) => response,
    (error) => {
      const status = error.response?.status;
      if (status === 401) {
        // The token expired or was revoked. Clear it so the app shows the login
        // prompt instead of retrying forever with a dead credential.
        try {
          localStorage.removeItem('token');
          localStorage.removeItem('userId');
          localStorage.removeItem('user');
        } catch {
          /* ignore */
        }
      }
      return Promise.reject(normaliseError(error));
    },
  );

  return client;
};

/** Collapses axios/server/network failures into one predictable shape for the UI. */
const normaliseError = (error) => {
  const status = error.response?.status ?? null;
  const body = error.response?.data;

  return Object.assign(error, {
    status,
    // Every service returns the same ApiError body, so prefer its message.
    userMessage:
      body?.message ||
      (status === 429
        ? `Too many requests. Retry in ${error.response?.headers?.['retry-after'] ?? 'a few'} seconds.`
        : status === 401
          ? 'Your session expired. Please sign in again.'
          : status === 503 || status === 504
            ? 'A service is temporarily unavailable. Please try again shortly.'
            : error.code === 'ECONNABORTED'
              ? 'The request timed out.'
              : 'Something went wrong. Please try again.'),
    fieldErrors: body?.fieldErrors ?? null,
    isPending: status === 202,
    isRateLimited: status === 429,
  });
};

const api = createClient(8000);
const aiApi = createClient(45000);

// --- Activities -------------------------------------------------------------

export const getActivities = (page = 0, size = 20) =>
  api.get('/activities', { params: { page, size } }).then((r) => r.data);

export const getLiveStats = () => api.get('/activities/stats').then((r) => r.data);

export const addActivity = (activity) => api.post('/activities', activity).then((r) => r.data);

export const getActivity = (id) => api.get(`/activities/${id}`).then((r) => r.data);

// --- Recommendations --------------------------------------------------------

/**
 * Recommendations are generated asynchronously after an activity is logged, so a
 * 202 here is expected rather than an error. It is surfaced as `pending: true` so
 * the caller can show "still working" instead of a failure.
 */
export const getActivityRecommendation = (activityId) =>
  aiApi
    .get(`/recommendations/activity/${activityId}`)
    .then((r) => ({ pending: false, data: r.data }))
    .catch((error) => {
      if (error.isPending) return { pending: true, data: null };
      throw error;
    });

export const getMyRecommendations = (page = 0, size = 10) =>
  aiApi.get('/recommendations/me', { params: { page, size } }).then((r) => r.data);

// --- User profile -----------------------------------------------------------

export const getMyProfile = () => api.get('/users/me').then((r) => r.data);

export const updateMyProfile = (profile) => api.put('/users/me', profile).then((r) => r.data);

// --- RAG knowledge base -----------------------------------------------------

export const getRagChunks = (category = 'ALL') =>
  api.get('/recommendations/rag/chunks', { params: { category } }).then((r) => r.data);

export const getRagStats = () => api.get('/recommendations/rag/stats').then((r) => r.data);

export const queryRagKnowledge = (query, category = 'ALL', maxResults = 4, minScore = null) =>
  aiApi
    .post('/recommendations/rag/query', { query, category, maxResults, minScore })
    .then((r) => r.data);

export const reindexRagKnowledge = () =>
  aiApi.post('/recommendations/rag/reindex').then((r) => r.data);

export default api;
