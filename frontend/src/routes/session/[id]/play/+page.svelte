<script lang="ts">
  import { onMount, onDestroy } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/stores';
  import { sessionStore } from '$lib/stores/session';
  import Spectrum from '../../../../components/Spectrum.svelte';
  import RevealAnimation from '../../../../components/RevealAnimation.svelte';

  const sessionId = $derived($page.params.id);
  let initialized = $state(false);
  let spectrumValue = $state(0.5);
  let showReveal = $state(false);
  let revealKey = $state(0);

  onMount(async () => {
    // Reuse existing session connection if already initialized from lobby
    if (!sessionStore.session) {
      const participantId = sessionStorage.getItem(`participant_${sessionId}`);
      if (!participantId) {
        await goto('/');
        return;
      }
      await sessionStore.joinSession(sessionId, participantId);
    }
    initialized = true;
  });

  // Watch for reveal
  $effect(() => {
    if (sessionStore.revealedResponses && !showReveal) {
      showReveal = true;
      revealKey++;
    } else if (!sessionStore.revealedResponses) {
      showReveal = false;
    }
  });

  // Watch for session end
  $effect(() => {
    if (initialized && sessionStore.session?.status === 'completed') {
      goto(`/session/${sessionId}/results`);
    }
  });

  function handleLockIn() {
    sessionStore.submitResponse(spectrumValue);
  }

  function handleUnlock() {
    sessionStore.unlockResponse();
  }

  function handleReveal() {
    sessionStore.reveal();
  }

  function handleNextRound() {
    showReveal = false;
    sessionStore.advanceRound();
  }

  function handleEndSession() {
    sessionStore.endSession();
  }

  const progressPercent = $derived(
    sessionStore.totalParticipants > 0
      ? Math.round((sessionStore.responseCount / sessionStore.totalParticipants) * 100)
      : 0
  );
</script>

<svelte:head>
  <title>Play — {sessionStore.session?.name ?? 'Wavelength'}</title>
</svelte:head>

{#if sessionStore.loading || !initialized}
  <div class="flex flex-1 flex-col items-center justify-center gap-4 px-4">
    <div class="skeleton h-8 w-64 rounded-lg"></div>
    <div class="skeleton mt-4 h-10 w-full max-w-lg rounded-full"></div>
  </div>
{:else if sessionStore.error}
  <div class="flex flex-1 items-center justify-center px-4">
    <div class="rounded-xl border border-red-500/30 bg-red-950/50 p-8 text-center">
      <p class="text-red-300">{sessionStore.error}</p>
      <a href="/" class="mt-4 inline-block text-sm text-indigo-400 hover:text-indigo-300">← Home</a>
    </div>
  </div>
{:else}
  <div class="flex flex-1 flex-col items-center justify-center px-4 py-8">
    <!-- Reveal overlay -->
    {#if showReveal && sessionStore.revealedResponses && sessionStore.currentPrompt}
      {#key revealKey}
        <RevealAnimation
          responses={sessionStore.revealedResponses}
          stats={sessionStore.revealedStats}
          prompt={sessionStore.currentPrompt}
          participants={sessionStore.participants}
          anonymous={sessionStore.session?.anonymous ?? false}
          myParticipantId={sessionStore.myParticipantId}
          isFacilitator={sessionStore.isFacilitator}
          onNext={handleNextRound}
          onEnd={handleEndSession}
        />
      {/key}
    {:else if sessionStore.currentPrompt}
      <div class="w-full max-w-2xl">
        <!-- Prompt -->
        <div class="mb-10 text-center">
          <p class="text-xs font-medium uppercase tracking-wider text-slate-500">
            Where do you stand?
          </p>
          <h2 class="mt-2 text-2xl font-bold text-white sm:text-3xl">
            {sessionStore.currentPrompt.leftLabel}
            <span class="mx-3 text-slate-500">↔</span>
            {sessionStore.currentPrompt.rightLabel}
          </h2>
        </div>

        <!-- Spectrum -->
        <div class="mb-8">
          <Spectrum
            leftLabel={sessionStore.currentPrompt.leftLabel}
            rightLabel={sessionStore.currentPrompt.rightLabel}
            bind:value={spectrumValue}
            locked={sessionStore.myResponseLocked}
            disabled={false}
            onLockIn={handleLockIn}
            onUnlock={handleUnlock}
          />
        </div>

        <!-- Response count progress -->
        <div
          class="mb-8 rounded-xl border border-slate-700/50 bg-slate-800/50 px-5 py-4"
          aria-live="polite"
          aria-atomic="true"
        >
          <div class="mb-2 flex items-center justify-between text-sm">
            <span class="text-slate-400">Responses</span>
            <span class="font-medium text-white">
              {sessionStore.responseCount} / {sessionStore.totalParticipants}
            </span>
          </div>
          <div class="h-1.5 overflow-hidden rounded-full bg-slate-700">
            <div
              class="h-full rounded-full bg-indigo-500 transition-all duration-500"
              style="width: {progressPercent}%"
            ></div>
          </div>
          {#if sessionStore.responseCount === sessionStore.totalParticipants && sessionStore.totalParticipants > 0}
            <p class="mt-2 text-center text-xs text-emerald-400">Everyone has answered!</p>
          {/if}
        </div>

        <!-- Facilitator controls -->
        {#if sessionStore.isFacilitator}
          <div class="flex flex-col gap-3 sm:flex-row">
            <button
              onclick={handleReveal}
              class="flex h-11 flex-1 items-center justify-center gap-2 rounded-xl bg-pink-600 font-medium
                text-white transition-all hover:bg-pink-500 active:scale-[0.98]"
            >
              <svg
                class="h-5 w-5"
                fill="none"
                viewBox="0 0 24 24"
                stroke="currentColor"
                stroke-width="2"
              >
                <path
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  d="M15 12a3 3 0 11-6 0 3 3 0 016 0z"
                />
                <path
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z"
                />
              </svg>
              Reveal Answers
            </button>
          </div>
          <p class="mt-2 text-center text-xs text-slate-600">Only you see these controls</p>
        {/if}
      </div>
    {:else}
      <!-- No current prompt — waiting for facilitator -->
      <div class="text-center">
        <div class="mb-4 text-4xl">⏳</div>
        <h2 class="text-lg font-semibold text-white">Waiting for next prompt…</h2>
        <p class="mt-1 text-slate-400">The facilitator will start the next round shortly.</p>
      </div>
    {/if}

    <!-- WS status -->
    {#if sessionStore.wsStatus === 'reconnecting'}
      <div class="fixed bottom-4 left-1/2 -translate-x-1/2 flex items-center gap-2 rounded-full
        border border-amber-500/30 bg-amber-950/80 px-4 py-2 text-sm text-amber-300 backdrop-blur">
        <svg class="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24">
          <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
          <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z"></path>
        </svg>
        Reconnecting…
      </div>
    {/if}
  </div>
{/if}
