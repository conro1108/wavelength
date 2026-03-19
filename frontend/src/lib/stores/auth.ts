import { browser } from '$app/environment';
import type Clerk from '@clerk/clerk-js';
import { api } from '../api';

type ClerkInstance = InstanceType<typeof Clerk>;

interface AuthState {
  clerk: ClerkInstance | null;
  isLoaded: boolean;
  isSignedIn: boolean;
  userId: string | null;
  displayName: string | null;
  avatarUrl: string | null;
  token: string | null;
}

function createAuthStore() {
  let state = $state<AuthState>({
    clerk: null,
    isLoaded: false,
    isSignedIn: false,
    userId: null,
    displayName: null,
    avatarUrl: null,
    token: null
  });

  async function init(): Promise<void> {
    if (!browser) return;

    const publishableKey = import.meta.env.VITE_CLERK_PUBLISHABLE_KEY;
    if (!publishableKey) {
      console.warn('[Auth] VITE_CLERK_PUBLISHABLE_KEY not set — auth disabled');
      state.isLoaded = true;
      return;
    }

    try {
      const { default: ClerkConstructor } = await import('@clerk/clerk-js');
      const clerk = new ClerkConstructor(publishableKey);
      await clerk.load({
        appearance: {
          variables: {
            colorPrimary: '#6366f1',
            colorBackground: '#0f172a',
            colorText: '#f8fafc',
            colorTextSecondary: '#94a3b8',
            colorInputBackground: '#1e293b',
            colorInputText: '#f8fafc',
            borderRadius: '0.5rem'
          }
        }
      });

      state.clerk = clerk as unknown as ClerkInstance;
      await refreshAuthState(clerk as unknown as ClerkInstance);

      // Listen for auth changes
      clerk.addListener(async () => {
        await refreshAuthState(clerk as unknown as ClerkInstance);
      });
    } catch (err) {
      console.error('[Auth] Clerk init failed:', err);
      state.isLoaded = true;
    }
  }

  async function refreshAuthState(clerk: ClerkInstance): Promise<void> {
    const user = clerk.user;
    const isSignedIn = !!user;

    let token: string | null = null;
    if (isSignedIn) {
      try {
        token = await clerk.session?.getToken() ?? null;
      } catch {
        token = null;
      }
    }

    const wasSignedIn = state.isSignedIn;
    state.isLoaded = true;
    state.isSignedIn = isSignedIn;
    state.userId = user?.id ?? null;
    state.displayName =
      user?.fullName ?? user?.username ?? user?.primaryEmailAddress?.emailAddress ?? null;
    state.avatarUrl = user?.imageUrl ?? null;
    state.token = token;

    // Upsert user in backend on sign-in
    if (isSignedIn && !wasSignedIn && token && state.displayName) {
      try {
        await api.upsertUser(state.displayName, token, state.avatarUrl ?? undefined);
      } catch (err) {
        console.warn('[Auth] upsertUser failed:', err);
      }
    }
  }

  async function getToken(): Promise<string | null> {
    if (!state.clerk || !state.isSignedIn) return null;
    try {
      const token = await state.clerk.session?.getToken();
      state.token = token ?? null;
      return state.token;
    } catch {
      return null;
    }
  }

  async function signOut(): Promise<void> {
    if (state.clerk) {
      await state.clerk.signOut();
    }
  }

  return {
    get isLoaded() { return state.isLoaded; },
    get isSignedIn() { return state.isSignedIn; },
    get userId() { return state.userId; },
    get displayName() { return state.displayName; },
    get avatarUrl() { return state.avatarUrl; },
    get token() { return state.token; },
    get clerk() { return state.clerk; },
    init,
    getToken,
    signOut
  };
}

export const authStore = createAuthStore();

export async function waitForAuth(maxAttempts = 50, intervalMs = 100): Promise<boolean> {
  let attempts = 0;
  while (!authStore.isLoaded && attempts < maxAttempts) {
    await new Promise((r) => setTimeout(r, intervalMs));
    attempts++;
  }
  return authStore.isLoaded;
}
