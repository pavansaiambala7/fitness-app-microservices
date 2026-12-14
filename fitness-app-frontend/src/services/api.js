import axios from 'axios';
import { store } from '../store/store';
import { logout } from '../store/authSlice';

const API_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

/**
 * Two clients, because a stats poll and an AI generation call have nothing in
 * common latency-wise.
 */
const createClient = (timeout) => {
  const client = axios.create({ baseURL: API_URL, timeout });

  client.interceptors.request.use((config) => {
    // The token issued by POST /auth/login. No user id is ever sent: every service
    // reads it from the verified token's subject.
    const token = store.getState().auth.token;
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  });

  client.interceptors.response.use(
    (response) => response,
    (error) => {
      const status = error.response?.status;
      const isAuthCall = error.config?.url?.startsWith('/auth/');
      // An expired or revoked token: sign out and go to the login page, instead of
      // retrying forever with a dead credential. A 401 from /auth/login itself just
      // means a wrong password and is shown on the form.
      if (status === 401 && !isAuthCall) {
        store.dispatch(logout());
        if (window.location.pathname !== '/login') {
          window.location.assign('/login');
        }
      }
      return Promise.reject(normaliseError(error));
    },
  );

  return client;
};

/**
 * Collapses axios/server/network failures into one predictable shape for the UI.
 * Every service answers errors as RFC 7807 problem+json: `detail` is the human-readable
 * message, `fieldErrors` maps each invalid field to its message.
 */
const normaliseError = (error) => {
  const status = error.response?.status ?? null;
  const body = error.response?.data;

  return Object.assign(error, {
    status,
    userMessage:
      body?.detail ||
      (status === 429
        ? `Too many requests. Retry in ${error.response?.headers?.['retry-after'] ?? 'a few'} seconds.`
        : status === 401
          ? 'Your session expired. Please sign in again.'
          : status === 503 || status === 504
            ? 'A service is temporarily unavailable. Please try again shortly.'
            : error.code === 'ECONNABORTED'
              ? 'The request timed out.'
              : !error.response
                ? 'Unable to reach the fitness platform. Check your connection.'
                : 'Something went wrong. Please try again.'),
    fieldErrors: body?.fieldErrors ?? null,
    errorCode: body?.errorCode ?? null,
    requestId: body?.requestId ?? null,
    isPending: status === 202,
    isRateLimited: status === 429,
  });
};

const api = createClient(8000);
const aiApi = createClient(45000);

// --- Auth ----------------------------------------------------------------------

/** Both resolve to { token, tokenType, expiresAt, user }. */
export const login = (email, password) =>
  api.post('/auth/login', { email, password }).then((r) => r.data);

export const register = ({ email, password, firstName, lastName }) =>
  api.post('/auth/register', { email, password, firstName, lastName }).then((r) => r.data);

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
export const getActivityRecommendation = (activityId, waitSeconds = 20) =>
  aiApi
    // Long poll: the server holds the request open until the recommendation is stored
    // (200) or waitSeconds pass (202), instead of the browser polling every few seconds.
    .get(`/recommendations/activity/${activityId}`, { params: { waitSeconds } })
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
