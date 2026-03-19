<script lang="ts">
  import { onMount, onDestroy } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/stores';
  import { sessionStore } from '$lib/stores/session';
  import { authStore } from '$lib/stores/auth';
  import ParticipantList from '../../../../components/ParticipantList.svelte';

  const sessionId = $derived($page.params.id);
  let initialized = $state(false);
  let copied = $state(false);

  onMount(async () => {
    const participantId = sessionStorage.getItem(`participant_${sessionId}`);
    if (!participantId) {
      await goto('/');
      return;
    }

    await sessionStore.joinSession(sessionId, participantId);
    initialized = true;
  });

  onDestroy(() => {
    // Don't reset — play page will use same store
  });

  // Watch for session to go active → navigate to play
  $effect(() => {
    if (initialized && sessionStore.session?.status === 'active') {
      goto(`/session/${sessionId}/play`);
    }
    if (initialized && sessionStore.session?.status === 'completed') {
      goto(`/session/${sessionId}/results`);
    }
  });

  async function copyInviteLink() {
    const url = `${window.location.origin}/?code=${sessionStore.session?.code}`;
    await navigator.clipboard.writeText(url);
    copied = true;
    setTimeout(() => (copied = false), 2000);
  }

  async function handleStart() {
    sessionStore.advanceRound();
  }
</script>

<svelte:head>
  <title>Lobby — {sessionStore.session?.name ?? 'Wavelength'}</title>
</svelte:head>

{#if sessionStore.loading || !initialized}
  <div class="flex flex-1 flex-col items-center justify-center gap-4">
    <div class="skeleton h-8 w-48 rounded-lg"></div>
    <div class="skeleton h-4 w-32 rounded"></div>
    <div class="mt-4 flex flex-col gap-2">
      {#each [1, 2, 3] as _}
        <div class="skeleton h-14 w-72 rounded-xl"></div>
      {/each}
    </div>
  </div>
{:else if sessionStore.error}
  <div class="flex flex-1 items-center justify-center px-4">
    <div class="rounded-xl border border-red-500/30 bg-red-950/50 p-8 text-center">
      <p class="text-red-300">{sessionStore.error}</p>
      <a href="/" class="mt-4 inline-block text-sm text-indigo-400 hover:text-indigo-300">
        ← Back to home
      </a>
    </div>
  </div>
{:else}
  <div class="mx-auto flex w-full max-w-lg flex-col items-center px-4 py-10">
    <!-- Session header -->
    <div class="mb-8 text-center">
      <div class="mb-2 flex items-center justify-center gap-2">
        <span class="h-2 w-2 animate-pulse rounded-full bg-amber-400"></span>
        <span class="text-sm text-amber-300">Waiting for session to start</span>
      </div>
      <h1 class="text-2xl font-bold text-white">{sessionStore.session?.name}</h1>
      <p class="mt-1 text-slate-400">
        {sessionStore.participants.length} participant{sessionStore.participants.length !== 1 ? 's' : ''} in the lobby
      </p>
    </div>

    <!-- Join code card -->
    {#if sessionStore.session}
      <div class="mb-8 w-full rounded-2xl border border-slate-700/50 bg-slate-800/50 p-6 text-center">
        <p class="mb-2 text-sm text-slate-400">Share this code</p>
        <div class="mb-4 font-mono text-5xl font-bold tracking-widest text-white">
          {sessionStore.session.code}
        </div>
        <button
          onclick={copyInviteLink}
          class="flex h-10 w-full items-center justify-center gap-2 rounded-lg border border-slate-600
            text-sm text-slate-300 transition-all hover:border-indigo-500/50 hover:text-indigo-300"
        >
          {#if copied}
            <svg class="h-4 w-4 text-emerald-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M5 13l4 4L19 7" />
            </svg>
            Copied!
          {:else}
            <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M8 5H6a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2v-1M8 5a2 2 0 002 2h2a2 2 0 002-2M8 5a2 2 0 012-2h2a2 2 0 012 2m0 0h2a2 2 0 012 2v3m2 4H10m0 0l3-3m-3 3l3 3" />
            </svg>
            Copy invite link
          {/if}
        </button>
      </div>
    {/if}

    <!-- Participant list -->
    <div class="mb-8 w-full">
      <ParticipantList
        participants={sessionStore.participants}
        facilitatorId={sessionStore.session?.facilitatorId}
        myParticipantId={sessionStore.myParticipantId}
      />
    </div>

    <!-- Facilitator start button -->
    {#if sessionStore.isFacilitator}
      <button
        onclick={handleStart}
        disabled={sessionStore.participants.length < 1}
        class="flex h-12 w-full items-center justify-center gap-2 rounded-xl bg-indigo-600 font-semibold
          text-white transition-all hover:bg-indigo-500 active:scale-[0.98]
          disabled:cursor-not-allowed disabled:opacity-50"
      >
        Start Session
        <svg class="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
          <path stroke-linecap="round" stroke-linejoin="round" d="M13 7l5 5m0 0l-5 5m5-5H6" />
        </svg>
      </button>
      {#if sessionStore.participants.length < 2}
        <p class="mt-2 text-xs text-slate-500">Waiting for more participants to join…</p>
      {/if}
    {:else}
      <p class="text-sm text-slate-500">Waiting for the facilitator to start…</p>
    {/if}

    <!-- WS status indicator -->
    {#if sessionStore.wsStatus === 'reconnecting'}
      <div class="mt-6 flex items-center gap-2 text-sm text-amber-400">
        <svg class="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24">
          <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
          <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z"></path>
        </svg>
        Reconnecting…
      </div>
    {/if}
  </div>
{/if}
