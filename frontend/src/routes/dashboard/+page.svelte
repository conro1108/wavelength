<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { authStore } from '$lib/stores/auth';
  import { api, ApiError } from '$lib/api';
  import type { Session } from '$lib/types';

  type SessionWithRole = Session & { role: 'facilitator' | 'participant' };

  let sessions = $state<SessionWithRole[]>([]);
  let loading = $state(true);
  let error = $state<string | null>(null);

  onMount(async () => {
    let attempts = 0;
    while (!authStore.isLoaded && attempts < 50) {
      await new Promise((r) => setTimeout(r, 100));
      attempts++;
    }

    if (!authStore.isSignedIn) {
      await goto('/sign-in');
      return;
    }

    await loadSessions();
  });

  async function loadSessions() {
    loading = true;
    error = null;
    try {
      const token = await authStore.getToken();
      if (!token) throw new Error('Not authenticated');
      // Backend returns sessions for current user
      const data = (await api.getSession('me', token)) as unknown as SessionWithRole[];
      sessions = Array.isArray(data) ? data : [];
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        await goto('/sign-in');
        return;
      }
      error = err instanceof Error ? err.message : 'Failed to load sessions';
    } finally {
      loading = false;
    }
  }

  function formatDate(dateStr: string): string {
    return new Date(dateStr).toLocaleDateString('en-US', {
      month: 'short',
      day: 'numeric',
      year: 'numeric'
    });
  }

  const statusColors: Record<Session['status'], string> = {
    lobby: 'bg-amber-500/20 text-amber-300 border-amber-500/30',
    active: 'bg-emerald-500/20 text-emerald-300 border-emerald-500/30',
    completed: 'bg-slate-500/20 text-slate-400 border-slate-500/30'
  };
</script>

<svelte:head>
  <title>Dashboard — Wavelength</title>
</svelte:head>

<div class="mx-auto w-full max-w-4xl px-4 py-10">
  <div class="mb-8 flex items-center justify-between">
    <div>
      <h1 class="text-2xl font-bold text-white">Dashboard</h1>
      <p class="mt-1 text-slate-400">
        Welcome back, {authStore.displayName ?? 'there'}
      </p>
    </div>

    <a
      href="/session/new"
      class="flex h-11 items-center gap-2 rounded-lg bg-indigo-600 px-5 font-medium text-white
        transition-all hover:bg-indigo-500 active:scale-[0.98]"
    >
      <svg class="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
        <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
      </svg>
      New Session
    </a>
  </div>

  {#if loading}
    <div class="flex flex-col gap-3">
      {#each [1, 2, 3] as _}
        <div class="skeleton h-24 rounded-xl"></div>
      {/each}
    </div>
  {:else if error}
    <div class="rounded-xl border border-red-500/30 bg-red-950/50 px-6 py-8 text-center">
      <p class="text-red-300">{error}</p>
      <button
        onclick={loadSessions}
        class="mt-4 rounded-lg border border-red-500/30 px-4 py-2 text-sm text-red-300 transition-colors hover:bg-red-950"
      >
        Try again
      </button>
    </div>
  {:else if sessions.length === 0}
    <div class="flex flex-col items-center justify-center rounded-xl border border-slate-700/50 bg-slate-800/50 px-6 py-16">
      <div class="mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-indigo-500/10">
        <svg
          class="h-8 w-8 text-indigo-400"
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          stroke-width="1.5"
        >
          <path
            stroke-linecap="round"
            stroke-linejoin="round"
            d="M9.813 15.904L9 18.75l-.813-2.846a4.5 4.5 0 00-3.09-3.09L2.25 12l2.846-.813a4.5 4.5 0 003.09-3.09L9 5.25l.813 2.846a4.5 4.5 0 003.09 3.09L15.75 12l-2.846.813a4.5 4.5 0 00-3.09 3.09z"
          />
        </svg>
      </div>
      <h2 class="text-lg font-semibold text-white">No sessions yet</h2>
      <p class="mt-2 text-center text-slate-400">
        Create your first session to get started with team alignment.
      </p>
      <a
        href="/session/new"
        class="mt-6 flex h-11 items-center gap-2 rounded-lg bg-indigo-600 px-6 font-medium
          text-white transition-all hover:bg-indigo-500"
      >
        Create your first session
      </a>
    </div>
  {:else}
    <div class="flex flex-col gap-3">
      {#each sessions as session (session.id)}
        <a
          href={session.status === 'completed'
            ? `/session/${session.id}/results`
            : session.status === 'active'
              ? `/session/${session.id}/play`
              : `/session/${session.id}/lobby`}
          class="group flex items-center justify-between rounded-xl border border-slate-700/50 bg-slate-800/50
            px-5 py-4 transition-all hover:border-slate-600 hover:bg-slate-800"
        >
          <div class="min-w-0 flex-1">
            <div class="flex items-center gap-3">
              <h3 class="truncate font-semibold text-white group-hover:text-indigo-300 transition-colors">
                {session.name}
              </h3>
              <span
                class="shrink-0 rounded-full border px-2.5 py-0.5 text-xs font-medium {statusColors[
                  session.status
                ]}"
              >
                {session.status}
              </span>
            </div>
            <div class="mt-1 flex items-center gap-4 text-sm text-slate-500">
              <span>Code: <span class="font-mono text-slate-400">{session.code}</span></span>
              {#if session.participantCount}
                <span>{session.participantCount} participants</span>
              {/if}
              <span>{formatDate(session.createdAt)}</span>
            </div>
          </div>

          <svg
            class="ml-4 h-5 w-5 shrink-0 text-slate-600 transition-transform group-hover:translate-x-0.5 group-hover:text-slate-400"
            fill="none"
            viewBox="0 0 24 24"
            stroke="currentColor"
            stroke-width="2"
          >
            <path stroke-linecap="round" stroke-linejoin="round" d="M9 5l7 7-7 7" />
          </svg>
        </a>
      {/each}
    </div>
  {/if}
</div>
