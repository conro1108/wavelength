<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/stores';
  import { api, ApiError } from '$lib/api';
  import { authStore } from '$lib/stores/auth';
  import type { SessionSummary, RoundSummary } from '$lib/types';

  const sessionId = $derived($page.params.id);
  let summary = $state<SessionSummary | null>(null);
  let loading = $state(true);
  let error = $state<string | null>(null);
  let copied = $state(false);

  onMount(async () => {
    try {
      let attempts = 0;
      while (!authStore.isLoaded && attempts < 20) {
        await new Promise((r) => setTimeout(r, 100));
        attempts++;
      }
      const token = authStore.isSignedIn ? (await authStore.getToken()) ?? undefined : undefined;
      summary = await api.getSessionSummary(sessionId, token);
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        error = 'Session not found.';
      } else {
        error = err instanceof Error ? err.message : 'Failed to load results';
      }
    } finally {
      loading = false;
    }
  });

  function spreadLabel(spread: number): string {
    if (spread < 0.1) return 'Perfect alignment';
    if (spread < 0.2) return 'Very tight';
    if (spread < 0.35) return 'Mostly aligned';
    if (spread < 0.5) return 'Some spread';
    return 'Wide disagreement';
  }

  function spreadColor(spread: number): string {
    if (spread < 0.15) return 'text-emerald-400';
    if (spread < 0.35) return 'text-amber-400';
    return 'text-red-400';
  }

  function formatValue(v: number): string {
    return `${Math.round(v * 100)}%`;
  }

  async function copyMarkdown() {
    if (!summary) return;
    const lines = [
      `# ${summary.session.name} — Wavelength Results`,
      '',
      ...summary.rounds.map((r, i) => {
        const s = r.stats;
        return [
          `## Round ${i + 1}: ${r.prompt.leftLabel} ↔ ${r.prompt.rightLabel}`,
          `- Average: ${formatValue(s.average)}`,
          `- Spread: ${spreadLabel(s.spread)}`,
          ''
        ].join('\n');
      })
    ];

    await navigator.clipboard.writeText(lines.join('\n'));
    copied = true;
    setTimeout(() => (copied = false), 2000);
  }
</script>

<svelte:head>
  <title>Results — {summary?.session.name ?? 'Wavelength'}</title>
</svelte:head>

{#if loading}
  <div class="mx-auto w-full max-w-2xl px-4 py-10">
    <div class="skeleton mb-6 h-8 w-48 rounded-lg"></div>
    <div class="flex flex-col gap-4">
      {#each [1, 2, 3] as _}
        <div class="skeleton h-28 rounded-xl"></div>
      {/each}
    </div>
  </div>
{:else if error}
  <div class="flex flex-1 items-center justify-center px-4">
    <div class="rounded-xl border border-red-500/30 bg-red-950/50 p-8 text-center">
      <p class="text-red-300">{error}</p>
      <a href="/" class="mt-4 inline-block text-sm text-indigo-400 hover:text-indigo-300">← Home</a>
    </div>
  </div>
{:else if summary}
  <div class="mx-auto w-full max-w-2xl px-4 py-10">
    <div class="mb-8 flex items-start justify-between">
      <div>
        <p class="text-sm text-slate-400">Session complete</p>
        <h1 class="mt-1 text-2xl font-bold text-white">{summary.session.name}</h1>
        <p class="mt-1 text-slate-500">
          {summary.rounds.length} round{summary.rounds.length !== 1 ? 's' : ''}
        </p>
      </div>
      <button
        onclick={copyMarkdown}
        class="flex h-9 items-center gap-2 rounded-lg border border-slate-700 bg-slate-800 px-4 text-sm
          text-slate-300 transition-all hover:border-slate-600 hover:text-white"
      >
        {#if copied}
          ✓ Copied
        {:else}
          Export
        {/if}
      </button>
    </div>

    <!-- Highlights -->
    {#if summary.mostAlignedRound || summary.mostDivisiveRound}
      <div class="mb-8 grid grid-cols-1 gap-4 sm:grid-cols-2">
        {#if summary.mostAlignedRound}
          <div class="rounded-xl border border-emerald-500/20 bg-emerald-500/5 p-4">
            <p class="mb-1 text-xs font-medium text-emerald-400">Most aligned</p>
            <p class="font-medium text-white">
              {summary.mostAlignedRound.prompt.leftLabel} ↔ {summary.mostAlignedRound.prompt.rightLabel}
            </p>
            <p class="mt-1 text-sm text-emerald-300/70">
              {spreadLabel(summary.mostAlignedRound.stats.spread)}
            </p>
          </div>
        {/if}
        {#if summary.mostDivisiveRound}
          <div class="rounded-xl border border-pink-500/20 bg-pink-500/5 p-4">
            <p class="mb-1 text-xs font-medium text-pink-400">Most divisive</p>
            <p class="font-medium text-white">
              {summary.mostDivisiveRound.prompt.leftLabel} ↔ {summary.mostDivisiveRound.prompt.rightLabel}
            </p>
            <p class="mt-1 text-sm text-pink-300/70">
              {spreadLabel(summary.mostDivisiveRound.stats.spread)}
            </p>
          </div>
        {/if}
      </div>
    {/if}

    <!-- Rounds -->
    <div class="flex flex-col gap-4">
      {#each summary.rounds as round, i (round.round.id)}
        <div class="rounded-xl border border-slate-700/50 bg-slate-800/50 p-5">
          <div class="mb-4 flex items-start justify-between">
            <div>
              <p class="text-xs text-slate-500">Round {i + 1}</p>
              <h3 class="mt-0.5 font-semibold text-white">
                {round.prompt.leftLabel} ↔ {round.prompt.rightLabel}
              </h3>
            </div>
            {#if round.userAbsent}
              <span class="text-xs text-slate-500 italic">You weren't here</span>
            {:else if round.userResponse}
              <span class="text-xs text-indigo-400">
                You: {formatValue(round.userResponse.value)}
              </span>
            {/if}
          </div>

          {#if !round.userAbsent && round.responses.length > 0}
            <!-- Mini spectrum visualization -->
            <div class="relative mb-3 h-6">
              <div class="absolute inset-y-2 inset-x-0 overflow-hidden rounded-full">
                <div class="spectrum-gradient h-full w-full opacity-30"></div>
              </div>
              {#each round.responses as resp (resp.id)}
                <div
                  class="absolute top-0 h-6 w-1.5 rounded-full bg-white/60 transition-all"
                  style="left: calc({resp.value * 100}% - 3px)"
                  title={resp.participant?.displayName}
                ></div>
              {/each}
              {#if round.userResponse}
                <div
                  class="absolute top-0 h-6 w-1.5 rounded-full bg-indigo-400 ring-2 ring-indigo-400/50"
                  style="left: calc({round.userResponse.value * 100}% - 3px)"
                  title="Your answer"
                ></div>
              {/if}
            </div>

            <div class="flex items-center justify-between text-sm">
              <span class="text-slate-400">
                Avg: <span class="text-white">{formatValue(round.stats.average)}</span>
              </span>
              <span class="{spreadColor(round.stats.spread)} font-medium">
                {spreadLabel(round.stats.spread)}
              </span>
              <span class="text-slate-400">
                {round.stats.count} response{round.stats.count !== 1 ? 's' : ''}
              </span>
            </div>
          {:else if round.userAbsent}
            <p class="text-sm italic text-slate-600">—</p>
          {/if}
        </div>
      {/each}
    </div>

    <div class="mt-8 flex flex-col items-center gap-3 sm:flex-row">
      <a
        href="/"
        class="flex h-11 w-full items-center justify-center rounded-xl border border-slate-700 text-sm
          text-slate-300 transition-all hover:border-slate-600 hover:text-white sm:w-auto sm:px-6"
      >
        Back to home
      </a>
      {#if authStore.isSignedIn}
        <a
          href="/dashboard"
          class="flex h-11 w-full items-center justify-center rounded-xl bg-indigo-600 text-sm
            font-medium text-white transition-all hover:bg-indigo-500 sm:w-auto sm:px-6"
        >
          View all sessions
        </a>
      {:else}
        <a
          href="/sign-up"
          class="flex h-11 w-full items-center justify-center rounded-xl bg-indigo-600 text-sm
            font-medium text-white transition-all hover:bg-indigo-500 sm:w-auto sm:px-6"
        >
          Sign up to save history
        </a>
      {/if}
    </div>
  </div>
{/if}
