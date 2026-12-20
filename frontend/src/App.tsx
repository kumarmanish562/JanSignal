import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthProvider, useAuth } from './features/auth/AuthContext';
import { OperatorLayout } from './layouts/OperatorLayout';
import { LandingPage } from './pages/LandingPage';
import { LoginPage } from './pages/LoginPage';
import { AuthCallbackPage } from './pages/AuthCallbackPage';
import { OperatorDashboardPage } from './pages/OperatorDashboardPage';
import { CreateAnnouncementPage } from './pages/CreateAnnouncementPage';
import { VerificationQueuePage } from './pages/VerificationQueuePage';
import { ReconciliationPage } from './pages/ReconciliationPage';
import { AnnouncementHistoryPage } from './pages/AnnouncementHistoryPage';
import { VenueQrPage } from './pages/VenueQrPage';
import { PublicVenueFeedPage } from './pages/PublicVenueFeedPage';
import { PublicAnnouncementDetailPage } from './pages/PublicAnnouncementDetailPage';
import { AdminWorkspacePage } from './pages/AdminWorkspacePage';
import { TranslationCenterPage } from './pages/TranslationCenterPage';
import { AnalyticsPage } from './pages/AnalyticsPage';
import { AuditCenterPage } from './pages/AuditCenterPage';
import type { ReactNode } from 'react';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      refetchOnWindowFocus: false,
    },
  },
});

function ProtectedRoute({ children }: { children: ReactNode }) {
  const { isAuthenticated, isLoading } = useAuth();
  if (isLoading) {
    return <div className="min-h-screen flex items-center justify-center text-sm text-slate-600">Loading workspace…</div>;
  }
  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }
  return <>{children}</>;
}

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/" element={<LandingPage />} />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/auth/callback" element={<AuthCallbackPage />} />
            <Route path="/venue/:publicVenueId" element={<PublicVenueFeedPage />} />
            <Route path="/venue/:publicVenueId/announcements/:announcementId" element={<PublicAnnouncementDetailPage />} />

            <Route
              path="/operator"
              element={
                <ProtectedRoute>
                  <OperatorLayout />
                </ProtectedRoute>
              }
            >
              <Route index element={<Navigate to="/operator/dashboard" replace />} />
              <Route path="dashboard" element={<OperatorDashboardPage />} />
              <Route path="announcements/new" element={<CreateAnnouncementPage />} />
              <Route path="verification" element={<VerificationQueuePage />} />
              <Route path="reconciliation" element={<ReconciliationPage />} />
              <Route path="announcements" element={<AnnouncementHistoryPage />} />
              <Route path="translations" element={<TranslationCenterPage />} />
              <Route path="analytics" element={<AnalyticsPage />} />
              <Route path="audit" element={<AuditCenterPage />} />
              <Route path="venues" element={<VenueQrPage />} />
              <Route path="admin" element={<AdminWorkspacePage />} />
            </Route>
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}

export default App;
