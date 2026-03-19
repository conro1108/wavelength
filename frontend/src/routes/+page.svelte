<script lang="ts">
  import { goto } from '$app/navigation';
  import { authStore } from '$lib/stores/auth';
  import { api, ApiError } from '$lib/api';
  import JoinCode from '../components/JoinCode.svelte';

  let joinCode = $state('');
  let displayName = $state('');
  let loading = $state(false);
  let error = $state<string | null>(null);

  async function handleJoin(e: SubmitEvent) {
    e.preventDefault();
    error = null;

    const code = joinCode.trim().toUpperCase();
    if (code.length !== 6) {
      error = 'Join code must be 6 characters';
      return;
    }

    const name = displayName.trim();
    if (!authStore.isSignedIn && !name) {
      error = 'Please enter a display name';
      return;
    }

    loading = true;
    try {
      // If signed in and no display name given, use their Clerk name
      const effectiveName = name || authStore.displayName || 'Anonymous';
      const result = await api.joinSession({ code, displayName: effectiveName });

      // Store participantId and participantToken for WS auth
      sessionStorage.setItem(`participant_${result.session.id}`, result.participantId);
      sessionStorage.setItem(`participant_token_${result.session.id}`, result.participantToken);

      await goto(`/session/${result.session.id}/lobby`);
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.status === 404) {
          error = 'Session not found. Check the code and try again.';
        } else if (err.status === 409) {
          error = 'That display name is already taken in this session.';
        } else {
          error = err.message;
        }
      } else {
        error = 'Something went wrong. Please try again.';
      }
    } finally {
      loading = false;
    }
  }
</script>

<svelte:head>
  <title>Wavelength — Are you on the same wavelength?</title>
</svelte:head>

<div class="flex flex-1 flex-col items-center justify-center px-4 py-16">
  <!-- Hero section -->
  <div class="mb-12 text-center">
    <div class="mb-4 inline-flex items-center gap-2 rounded-full border border-indigo-500/30 bg-indigo-500/10 px-4 py-1.5 text-sm text-indigo-300">
      <span class="h-1.5 w-1.5 animate-pulse rounded-full bg-indigo-400"></span>
      Real-time team alignment
    </div>

    <h1 class="mb-4 text-4xl font-bold tracking-tight text-white sm:text-5xl lg:text-6xl">
      Are you on the same
      <span class="bg-gradient-to-r from-indigo-400 via-purple-400 to-pink-400 bg-clip-text text-transparent">
        wavelength?
      </span>
    </h1>

    <p class="mx-auto max-w-md text-lg text-slate-400">
      Place your answer on the spectrum, see where your team lands — instant alignment
      check for retros, decisions, and team-building.
    </p>
  </div>

  <!-- Spectrum preview (decorative) -->
  <div class="mb-12 w-full max-w-md">
    <div class="relative h-3 overflow-hidden rounded-full">
      <div class="spectrum-gradient h-full w-full"></div>
    </div>
    <div class="mt-1 flex justify-between text-xs text-slate-500">
      <span>Strongly disagree</span>
      <span>Strongly agree</span>
    </div>
  </div>

  <!-- Join form -->
  <div class="w-full max-w-sm">
    <form onsubmit={handleJoin} class="flex flex-col gap-4">
      <div>
        <label for="join-code" class="mb-2 block text-sm font-medium text-slate-300">
          Session code
        </label>
        <JoinCode bind:value={joinCode} disabled={loading} />
      </div>

      {#if !authStore.isSignedIn}
        <div>
          <label for="display-name" class="mb-2 block text-sm font-medium text-slate-300">
            Your display name
          </label>
          <input
            id="display-name"
            type="text"
            bind:value={displayName}
            placeholder="e.g. Alex"
            maxlength="30"
            disabled={loading}
            class="w-full rounded-lg border border-slate-700 bg-slate-800 px-4 py-3 text-white placeholder-slate-500
              transition-colors focus:border-indigo-500 focus:ring-1 focus:ring-indigo-500 focus:outline-none
              disabled:cursor-not-allowed disabled:opacity-50"
            autocomplete="nickname"
          />
        </div>
      {:else}
        <p class="text-sm text-slate-400">
          Joining as
          <span class="font-medium text-white">{authStore.displayName}</span>
        </p>
      {/if}

      {#if error}
        <p class="rounded-lg border border-red-500/30 bg-red-950/50 px-4 py-3 text-sm text-red-300" role="alert">
          {error}
        </p>
      {/if}

      <button
        type="submit"
        disabled={loading || joinCode.length !== 6}
        class="flex h-12 items-center justify-center rounded-lg bg-indigo-600 px-6 font-semibold
          text-white transition-all hover:bg-indigo-500 active:scale-[0.98]
          disabled:cursor-not-allowed disabled:opacity-50"
      >
        {#if loading}
          <svg class="mr-2 h-5 w-5 animate-spin" fill="none" viewBox="0 0 24 24">
            <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
            <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z"></path>
          </svg>
          Joining…
        {:else}
          Join Session
        {/if}
      </button>
    </form>

    <div class="mt-6 text-center">
      <p class="text-sm text-slate-500">
        Want to run a session?
        {#if authStore.isSignedIn}
          <a href="/session/new" class="text-indigo-400 hover:text-indigo-300 transition-colors">
            Create one →
          </a>
        {:else}
          <a href="/sign-in" class="text-indigo-400 hover:text-indigo-300 transition-colors">
            Sign in to create →
          </a>
        {/if}
      </p>
    </div>
  </div>
</div>
