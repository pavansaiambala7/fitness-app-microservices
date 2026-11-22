// Read from the environment so a deployed build can point at a different Keycloak
// and redirect URI without a code change. Vite inlines these at build time.
const keycloakUrl = import.meta.env.VITE_KEYCLOAK_URL || 'http://localhost:8181';
const realm = import.meta.env.VITE_KEYCLOAK_REALM || 'fitness-oauth2';

export const authConfig = {
  clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID || 'oauth2-pkce-client',
  authorizationEndpoint: `${keycloakUrl}/realms/${realm}/protocol/openid-connect/auth`,
  tokenEndpoint: `${keycloakUrl}/realms/${realm}/protocol/openid-connect/token`,
  logoutEndpoint: `${keycloakUrl}/realms/${realm}/protocol/openid-connect/logout`,
  redirectUri: import.meta.env.VITE_REDIRECT_URI || window.location.origin,
  scope: 'openid profile email offline_access',
  // Refresh silently rather than bouncing the user to the login page mid-session.
  autoLogin: false,
  onRefreshTokenExpire: (event) => event.logIn(),
};
