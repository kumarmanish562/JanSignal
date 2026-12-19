import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { getStoredAccessToken, logoutCognito, startCognitoLogin } from './cognitoAuth';
import { janSignalApi } from '../../services/janSignalApi';
import type {
  AccessibleTenantResponse,
  AccessibleVenueResponse,
  AuthMeResponse,
  OperatorMembershipSummary,
} from '../../types/api';

interface AuthContextValue {
  isAuthenticated: boolean;
  isLoading: boolean;
  me: AuthMeResponse | null;
  tenants: AccessibleTenantResponse[];
  venues: AccessibleVenueResponse[];
  roles: string[];
  selectedTenantId: string;
  selectedVenue: AccessibleVenueResponse | null;
  setSelectedTenantId: (id: string) => void;
  setSelectedVenueId: (id: string) => void;
  refreshWorkspace: () => Promise<void>;
  login: () => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<AuthMeResponse | null>(null);
  const [tenants, setTenants] = useState<AccessibleTenantResponse[]>([]);
  const [memberships, setMemberships] = useState<OperatorMembershipSummary[]>([]);
  const [venues, setVenues] = useState<AccessibleVenueResponse[]>([]);
  const [selectedTenantId, setSelectedTenantId] = useState<string>('');
  const [selectedVenueId, setSelectedVenueId] = useState<string>('');
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const refreshWorkspace = async () => {
    const token = getStoredAccessToken();
    if (!token) {
      setMe(null);
      setTenants([]);
      setVenues([]);
      setIsLoading(false);
      return;
    }

    setIsLoading(true);
    try {
      const [meRes, tenantRes, membershipRes] = await Promise.all([
        janSignalApi.getMe(),
        janSignalApi.getTenants(),
        janSignalApi.getMemberships().catch(() => [] as OperatorMembershipSummary[]),
      ]);
      setMe(meRes);
      setTenants(tenantRes);
      setMemberships(membershipRes);
      const activeTenant = selectedTenantId || tenantRes[0]?.tenantId || '';
      setSelectedTenantId(activeTenant);
      if (activeTenant) {
        const venueRes = await janSignalApi.getVenues(activeTenant);
        setVenues(venueRes);
        if (!selectedVenueId || !venueRes.some((v) => v.venueId === selectedVenueId)) {
          setSelectedVenueId(venueRes[0]?.venueId ?? '');
        }
      }
    } catch {
      setMe(null);
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    void refreshWorkspace();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const selectedVenue = venues.find((v) => v.venueId === selectedVenueId) ?? venues[0] ?? null;
  const roles = memberships.find((m) => m.tenantId === selectedTenantId)?.roles ?? [];

  return (
    <AuthContext.Provider
      value={{
        isAuthenticated: Boolean(me?.authenticated && getStoredAccessToken()),
        isLoading,
        me,
        tenants,
        venues,
        roles,
        selectedTenantId,
        selectedVenue,
        setSelectedTenantId,
        setSelectedVenueId,
        refreshWorkspace,
        login: startCognitoLogin,
        logout: logoutCognito,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
