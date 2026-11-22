import { createSlice } from '@reduxjs/toolkit';

// localStorage can throw in private-browsing modes, and a half-written value from
// an older build can be unparseable. Neither should stop the app from loading.
const readJson = (key) => {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
};

const readString = (key) => {
  try {
    return localStorage.getItem(key) || null;
  } catch {
    return null;
  }
};

const write = (key, value) => {
  try {
    if (value === null || value === undefined) localStorage.removeItem(key);
    else localStorage.setItem(key, value);
  } catch {
    /* storage unavailable; state still lives in the store for this session */
  }
};

const authSlice = createSlice({
  name: 'auth',
  initialState: {
    user: readJson('user'),
    token: readString('token'),
    // Was `localStorage.getItem('userId') | null` - a bitwise OR, which coerces the
    // string to a 32-bit int and always evaluated to 0.
    userId: readString('userId'),
  },
  reducers: {
    setCredentials: (state, action) => {
      const { token, user } = action.payload || {};
      state.user = user ?? null;
      state.token = token ?? null;
      // The Keycloak subject claim is the canonical user id across all services.
      state.userId = user?.sub ?? null;

      write('token', state.token);
      write('user', state.user ? JSON.stringify(state.user) : null);
      write('userId', state.userId);
    },
    logout: (state) => {
      state.user = null;
      state.token = null;
      state.userId = null;

      write('token', null);
      write('user', null);
      write('userId', null);
    },
  },
});

export const { setCredentials, logout } = authSlice.actions;
export const selectIsAuthenticated = (state) => Boolean(state.auth.token);
export const selectUserId = (state) => state.auth.userId;
export default authSlice.reducer;
