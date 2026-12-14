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

/** A token past its expiry is useless; drop it on load instead of sending it and getting a 401. */
const initialToken = () => {
  const token = readString('token');
  const expiresAt = readString('tokenExpiresAt');
  if (token && expiresAt && Date.parse(expiresAt) <= Date.now()) {
    write('token', null);
    write('tokenExpiresAt', null);
    write('user', null);
    return null;
  }
  return token;
};

const token = initialToken();

const authSlice = createSlice({
  name: 'auth',
  initialState: {
    token,
    expiresAt: token ? readString('tokenExpiresAt') : null,
    user: token ? readJson('user') : null,
  },
  reducers: {
    /** Payload is the server's AuthResponse: { token, expiresAt, user }. */
    setCredentials: (state, action) => {
      const { token: newToken, expiresAt, user } = action.payload || {};
      state.token = newToken ?? null;
      state.expiresAt = expiresAt ?? null;
      state.user = user ?? null;
      write('token', state.token);
      write('tokenExpiresAt', state.expiresAt);
      write('user', state.user ? JSON.stringify(state.user) : null);
    },
    /** After a profile save, so flags like profileComplete stay current. */
    updateUser: (state, action) => {
      state.user = action.payload ?? state.user;
      write('user', state.user ? JSON.stringify(state.user) : null);
    },
    logout: (state) => {
      state.token = null;
      state.expiresAt = null;
      state.user = null;
      write('token', null);
      write('tokenExpiresAt', null);
      write('user', null);
    },
  },
});

export const { setCredentials, updateUser, logout } = authSlice.actions;
export const selectIsAuthenticated = (state) => Boolean(state.auth.token);
export const selectUser = (state) => state.auth.user;
// The user id is the server-assigned UUID - the token's subject - never a placeholder.
export const selectUserId = (state) => state.auth.user?.id ?? null;
export default authSlice.reducer;
