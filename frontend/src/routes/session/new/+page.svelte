<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { authStore } from '$lib/stores/auth';
  import { api, ApiError } from '$lib/api';
  import PromptForm from '../../../components/PromptForm.svelte';
  import Spectrum from '../../../components/Spectrum.svelte';

  interface PromptEntry {
    leftLabel: string;
    rightLabel: string;
    id: string;
  }

  let sessionName = $state('');
  let prompts = $state<PromptEntry[]>([{ leftLabel: '', rightLabel: '', id: crypto.randomUUID() }]);
  let anonymous = $state(false);
  let timerSeconds = $state<number | null>(null);
  let timerEnabled = $state(false);
  let loading = $state(false);
  let error = $state<string | null>(null);
  let previewPromptIndex = $state<number | null>(null);
  let previewValue = $state(0.5);

  const PROMPT_PACKS = [
    {
      name: 'Team Retro',
      prompts: [
        { leftLabel: 'Sprint was chaotic', rightLabel: 'Sprint was smooth' },
        { leftLabel: 'Under-communicated', rightLabel: 'Over-communicated' },
        { leftLabel: 'Too much tech debt', rightLabel: 'Just right tech debt' }
      ]
    },
    {
      name: 'Decision Check',
      prompts: [
        { leftLabel: 'Too risky', rightLabel: 'Not risky enough' },
        { leftLabel: 'Move slower', rightLabel: 'Move faster' },
        { leftLabel: 'Need more data', rightLabel: 'Ready to decide' }
      ]
    },
    {
      name: 'Icebreaker',
      prompts: [
        { leftLabel: 'Early bird', rightLabel: 'Night owl' },
        { leftLabel: 'Introvert', rightLabel: 'Extrovert' },
        { leftLabel: 'Planner', rightLabel: 'Spontaneous' }
      ]
    }
  ];

  onMount(async () => {
    let attempts = 0;
    while (!authStore.isLoaded && attempts < 50) {
      await new Promise((r) => setTimeout(r, 100));
      attempts++;
    }

    if (!authStore.isSignedIn) {
      await goto('/sign-in');
    }
  });

  function addPromptPack(pack: (typeof PROMPT_PACKS)[0]) {
    const newPrompts = pack.prompts.map((p) => ({ ...p, id: crypto.randomUUID() }));
    prompts = [...prompts.filter((p) => p.leftLabel || p.rightLabel), ...newPrompts];
  }

  function parseBulkImport(text: string) {
    const lines = text
      .split('\n')
      .map((l) => l.trim())
      .filter(Boolean);
    const parsed = lines
      .map((line) => {
        const parts = line.split('|').map((s) => s.trim());
        if (parts.length === 2) {
          return { leftLabel: parts[0], rightLabel: parts[1], id: crypto.randomUUID() };
        }
        return null;
      })
      .filter((p): p is PromptEntry => p !== null);

    if (parsed.length > 0) {
      prompts = [...prompts.filter((p) => p.leftLabel || p.rightLabel), ...parsed];
      showBulkImport = false;
      bulkText = '';
    }
  }

  let showBulkImport = $state(false);
  let bulkText = $state('');

  const validPrompts = $derived(
    prompts.filter((p) => p.leftLabel.trim() && p.rightLabel.trim())
  );

  const tooManyPrompts = $derived(validPrompts.length > 15);

  async function handleSubmit(e: SubmitEvent) {
    e.preventDefault();
    error = null;

    if (!sessionName.trim()) {
      error = 'Session name is required';
      return;
    }
    if (validPrompts.length === 0) {
      error = 'Add at least one prompt';
      return;
    }

    loading = true;
    try {
      const token = await authStore.getToken();
      if (!token) throw new Error('Not authenticated');

      const session = await api.createSession(
        {
          name: sessionName.trim(),
          prompts: validPrompts.map((p) => ({
            leftLabel: p.leftLabel.trim(),
            rightLabel: p.rightLabel.trim()
          })),
          anonymous,
          timerSeconds: timerEnabled && timerSeconds ? timerSeconds : undefined
        },
        token
      );

      sessionStorage.setItem(`participant_${session.id}`, session.facilitatorId ?? '');
      await goto(`/session/${session.id}/lobby`);
    } catch (err) {
      error = err instanceof Error ? err.message : 'Failed to create session';
    } finally {
      loading = false;
    }
  }
</script>

<svelte:head>
  <title>New Session — Wavelength</title>
</svelte:head>

<div class="mx-auto w-full max-w-2xl px-4 py-10">
  <div class="mb-8">
    <a
      href="/dashboard"
      class="mb-4 inline-flex items-center gap-1 text-sm text-slate-400 transition-colors hover:text-white"
    >
      <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
        <path stroke-linecap="round" stroke-linejoin="round" d="M15 19l-7-7 7-7" />
      </svg>
      Back to dashboard
    </a>
    <h1 class="text-2xl font-bold text-white">Create a session</h1>
    <p class="mt-1 text-slate-400">Set up prompts for your team to respond to</p>
  </div>

  <form onsubmit={handleSubmit} class="flex flex-col gap-8">
    <!-- Session name -->
    <div>
      <label for="session-name" class="mb-2 block text-sm font-medium text-slate-300">
        Session name
      </label>
      <input
        id="session-name"
        type="text"
        bind:value={sessionName}
        placeholder="e.g. Sprint 42 Retro"
        maxlength="80"
        disabled={loading}
        class="w-full rounded-lg border border-slate-700 bg-slate-800 px-4 py-3 text-white placeholder-slate-500
          transition-colors focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500
          disabled:opacity-50"
      />
    </div>

    <!-- Prompt packs -->
    <div>
      <div class="mb-3 flex items-center justify-between">
        <span class="text-sm font-medium text-slate-300">Quick-start with a prompt pack</span>
      </div>
      <div class="flex flex-wrap gap-2">
        {#each PROMPT_PACKS as pack}
          <button
            type="button"
            onclick={() => addPromptPack(pack)}
            class="rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-sm text-slate-300
              transition-colors hover:border-indigo-500/50 hover:text-indigo-300"
          >
            + {pack.name}
          </button>
        {/each}
        <button
          type="button"
          onclick={() => (showBulkImport = !showBulkImport)}
          class="rounded-lg border border-slate-700 bg-slate-800 px-3 py-1.5 text-sm text-slate-300
            transition-colors hover:border-slate-600 hover:text-white"
        >
          Bulk import
        </button>
      </div>

      {#if showBulkImport}
        <div class="mt-3 rounded-lg border border-slate-700 bg-slate-800/50 p-4">
          <label class="mb-2 block text-sm text-slate-400">
            Paste prompts as <code class="text-indigo-300">left label | right label</code>, one per line
          </label>
          <textarea
            bind:value={bulkText}
            rows="4"
            placeholder="Too risky | Not risky enough&#10;Move slower | Move faster"
            class="w-full resize-none rounded-lg border border-slate-600 bg-slate-900 px-3 py-2 text-sm
              text-white placeholder-slate-600 focus:border-indigo-500 focus:outline-none"
          ></textarea>
          <button
            type="button"
            onclick={() => parseBulkImport(bulkText)}
            class="mt-2 rounded-lg bg-indigo-600 px-4 py-1.5 text-sm text-white hover:bg-indigo-500"
          >
            Import
          </button>
        </div>
      {/if}
    </div>

    <!-- Prompts list -->
    <div>
      <div class="mb-3 flex items-center justify-between">
        <span class="text-sm font-medium text-slate-300">
          Prompts
          <span class="ml-1 text-slate-500">({validPrompts.length}{tooManyPrompts ? ' — consider trimming' : ''})</span>
        </span>
        {#if validPrompts.length > 0}
          <button
            type="button"
            onclick={() => (previewPromptIndex = previewPromptIndex === null ? 0 : null)}
            class="text-xs text-indigo-400 transition-colors hover:text-indigo-300"
          >
            {previewPromptIndex !== null ? 'Hide preview' : 'Preview'}
          </button>
        {/if}
      </div>

      {#if tooManyPrompts}
        <p class="mb-3 rounded-lg border border-amber-500/30 bg-amber-950/30 px-4 py-2 text-sm text-amber-300">
          More than 15 prompts can make sessions feel long. Consider splitting into multiple sessions.
        </p>
      {/if}

      <PromptForm bind:prompts />

      {#if previewPromptIndex !== null && validPrompts[previewPromptIndex]}
        <div class="mt-4 rounded-xl border border-indigo-500/20 bg-indigo-500/5 p-5">
          <p class="mb-1 text-xs text-indigo-400">Preview</p>
          <p class="mb-4 text-center text-lg font-medium text-white">
            {validPrompts[previewPromptIndex].leftLabel} ↔ {validPrompts[previewPromptIndex].rightLabel}
          </p>
          <Spectrum
            leftLabel={validPrompts[previewPromptIndex].leftLabel}
            rightLabel={validPrompts[previewPromptIndex].rightLabel}
            bind:value={previewValue}
            locked={false}
            disabled={false}
          />
          {#if validPrompts.length > 1}
            <div class="mt-4 flex justify-center gap-2">
              <button
                type="button"
                onclick={() => {
                  if (previewPromptIndex !== null && previewPromptIndex > 0) previewPromptIndex--;
                }}
                disabled={previewPromptIndex === 0}
                class="rounded px-3 py-1 text-sm text-slate-400 hover:text-white disabled:opacity-30"
              >
                ← Prev
              </button>
              <span class="text-sm text-slate-500">
                {(previewPromptIndex ?? 0) + 1} / {validPrompts.length}
              </span>
              <button
                type="button"
                onclick={() => {
                  if (previewPromptIndex !== null && previewPromptIndex < validPrompts.length - 1)
                    previewPromptIndex++;
                }}
                disabled={previewPromptIndex === validPrompts.length - 1}
                class="rounded px-3 py-1 text-sm text-slate-400 hover:text-white disabled:opacity-30"
              >
                Next →
              </button>
            </div>
          {/if}
        </div>
      {/if}
    </div>

    <!-- Options -->
    <div class="flex flex-col gap-4 rounded-xl border border-slate-700/50 bg-slate-800/30 p-5">
      <h3 class="text-sm font-medium text-slate-300">Session options</h3>

      <label class="flex cursor-pointer items-start gap-3">
        <input
          type="checkbox"
          bind:checked={anonymous}
          class="mt-0.5 h-4 w-4 rounded border-slate-600 bg-slate-700 text-indigo-600 focus:ring-indigo-500"
        />
        <div>
          <span class="text-sm text-white">Anonymous responses</span>
          <p class="mt-0.5 text-xs text-slate-500">
            Show unlabeled dots — no per-person attribution on reveal
          </p>
        </div>
      </label>

      <label class="flex cursor-pointer items-start gap-3">
        <input
          type="checkbox"
          bind:checked={timerEnabled}
          class="mt-0.5 h-4 w-4 rounded border-slate-600 bg-slate-700 text-indigo-600 focus:ring-indigo-500"
        />
        <div class="flex-1">
          <span class="text-sm text-white">Auto-reveal timer</span>
          <p class="mt-0.5 text-xs text-slate-500">Automatically reveal after a set time</p>
          {#if timerEnabled}
            <div class="mt-2 flex items-center gap-2">
              <input
                type="number"
                bind:value={timerSeconds}
                min="10"
                max="300"
                placeholder="60"
                class="w-20 rounded border border-slate-600 bg-slate-900 px-2 py-1 text-sm text-white
                  focus:border-indigo-500 focus:outline-none"
              />
              <span class="text-xs text-slate-500">seconds</span>
            </div>
          {/if}
        </div>
      </label>
    </div>

    {#if error}
      <p class="rounded-lg border border-red-500/30 bg-red-950/50 px-4 py-3 text-sm text-red-300" role="alert">
        {error}
      </p>
    {/if}

    <button
      type="submit"
      disabled={loading || !sessionName.trim() || validPrompts.length === 0}
      class="flex h-12 items-center justify-center rounded-lg bg-indigo-600 font-semibold
        text-white transition-all hover:bg-indigo-500 active:scale-[0.99]
        disabled:cursor-not-allowed disabled:opacity-50"
    >
      {#if loading}
        <svg class="mr-2 h-5 w-5 animate-spin" fill="none" viewBox="0 0 24 24">
          <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
          <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z"></path>
        </svg>
        Creating…
      {:else}
        Create Session
      {/if}
    </button>
  </form>
</div>
