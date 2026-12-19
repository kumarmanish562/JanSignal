export const env = {
  apiBaseUrl: (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? 'http://localhost:8080',
  publicBaseUrl: (import.meta.env.VITE_PUBLIC_BASE_URL as string | undefined) ?? window.location.origin,
  cognitoDomain:
    (import.meta.env.VITE_COGNITO_DOMAIN as string | undefined) ??
    'https://ap-south-1sj8fydugu.auth.ap-south-1.amazoncognito.com',
  cognitoClientId: (import.meta.env.VITE_COGNITO_CLIENT_ID as string | undefined) ?? '65fl4leuq5bi7rf1d9iuok40d8',
  cognitoRedirectUri:
    (import.meta.env.VITE_COGNITO_REDIRECT_URI as string | undefined) ?? `${window.location.origin}/auth/callback`,
  cognitoLogoutUri:
    (import.meta.env.VITE_COGNITO_LOGOUT_URI as string | undefined) ?? `${window.location.origin}/`,
};
