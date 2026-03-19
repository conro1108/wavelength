<script lang="ts">
  import { onMount } from 'svelte';
  import type { Response, RoundStats, Participant, Prompt } from '$lib/types';

  interface Props {
    responses: Response[];
    stats: RoundStats | null;
    prompt: Prompt;
    participants: Participant[];
    anonymous: boolean;
    myParticipantId: string | null;
    isFacilitator: boolean;
    onNext: () => void;
    onEnd: () => void;
  }

  let {
    responses,
    stats,
    prompt,
    participants,
    anonymous,
    myParticipantId,
    isFacilitator,
    onNext,
    onEnd
  }: Props = $props();

  type Phase = 'countdown' | 'dropping' | 'done';
  let phase = $state<Phase>('countdown');
  let countdownValue = $state(3);
  let visibleMarkers = $state<Set<string>>(new Set());

  const isTight = $derived(stats ? stats.spread < 0.15 : false);

  const narrativeText = $derived.by(() => {
    if (!stats) return '';
    if (stats.spread < 0.1) return "You're on the same wavelength! 🎉";
    if (stats.spread < 0.2) return 'Tight consensus!';
    if (stats.spread < 0.35) return 'Mostly aligned.';
    if (stats.spread < 0.5) return 'Some spread in the room.';
    return 'All over the place!';
  });

  function getParticipant(participantId: string): Participant | undefined {
    return participants.find((p) => p.id === participantId);
  }

  function formatValue(v: number): string {
    return `${Math.round(v * 100)}%`;
  }

  const groupSize = $derived(responses.length);
  const useHeatmap = $derived(groupSize >= 16);
  const useStaggered = $derived(groupSize >= 6 && groupSize < 16);

  // For heatmap: bucket responses into bins
  const BINS = 20;
  const heatmapBins = $derived.by(() => {
    const bins = new Array(BINS).fill(0);
    for (const r of responses) {
      const bin = Math.min(Math.floor(r.value * BINS), BINS - 1);
      bins[bin]++;
    }
    const max = Math.max(...bins, 1);
    return bins.map((count) => ({ count, height: count / max }));
  });

  // Staggered vertical offsets for mid-size groups
  const markerOffsets = $derived.by(() => {
    const sorted = [...responses].sort((a, b) => a.value - b.value);
    const offsets = new Map<string, number>();
    let col = 0;
    let prevVal = -1;
    for (const r of sorted) {
      if (Math.abs(r.value - prevVal) < 0.05) {
        col++;
      } else {
        col = 0;
      }
      offsets.set(r.id, col);
      prevVal = r.value;
    }
    return offsets;
  });

  async function runCountdown() {
    for (let i = 3; i >= 1; i--) {
      countdownValue = i;
      await sleep(800);
    }
    phase = 'dropping';
    await dropMarkers();
  }

  async function dropMarkers() {
    const sorted = [...responses].sort((a, b) => a.value - b.value);
    for (const r of sorted) {
      await sleep(100);
      visibleMarkers = new Set([...visibleMarkers, r.id]);
    }
    await sleep(400);
    phase = 'done';

    if (isTight) {
      fireConfetti();
    }
  }

  function sleep(ms: number): Promise<void> {
    return new Promise((r) => setTimeout(r, ms));
  }

  async function fireConfetti() {
    try {
      const confetti = (await import('canvas-confetti')).default;
      confetti({
        particleCount: 120,
        spread: 80,
        origin: { y: 0.5 },
        colors: ['#6366f1', '#a855f7', '#ec4899', '#f8fafc']
      });
    } catch {
      // Confetti is optional
    }
  }

  onMount(() => {
    runCountdown();
  });
</script>

<div class="fixed inset-0 z-40 flex flex-col items-center justify-center bg-slate-900/95 backdrop-blur-sm">
  {#if phase === 'countdown'}
    <div class="flex flex-col items-center gap-4">
      <p class="text-slate-400">Revealing in…</p>
      <div class="text-9xl font-bold text-white tabular-nums" aria-live="assertive" aria-atomic="true">
        {countdownValue}
      </div>
    </div>
  {:else}
    <div class="w-full max-w-2xl px-4">
      <!-- Narrative -->
      {#if phase === 'done'}
        <div class="mb-6 text-center" aria-live="polite">
          <p class="text-xl font-semibold text-white">{narrativeText}</p>
          {#if stats}
            <p class="mt-1 text-slate-400">
              Average: <span class="text-white">{formatValue(stats.average)}</span>
              &nbsp;·&nbsp;
              Spread: <span class="text-white">{stats.spreadLabel}</span>
            </p>
          {/if}
        </div>
      {/if}

      <!-- Prompt labels -->
      <div class="mb-2 flex justify-between text-sm font-medium text-slate-400">
        <span class="max-w-[45%] truncate">{prompt.leftLabel}</span>
        <span class="max-w-[45%] truncate text-right">{prompt.rightLabel}</span>
      </div>

      <!-- Spectrum with markers -->
      <div class="relative">
        <!-- Track -->
        <div class="h-4 overflow-hidden rounded-full">
          <div class="spectrum-gradient h-full w-full"></div>
        </div>

        {#if useHeatmap}
          <!-- Heatmap visualization -->
          <div class="mt-1 flex h-16 items-end gap-px" aria-label="Response distribution histogram">
            {#each heatmapBins as bin, i}
              <div
                class="flex-1 rounded-t bg-white/40 transition-all"
                style="height: {bin.height * 100}%; min-height: {bin.count > 0 ? '4px' : '0'};"
                title="{bin.count} response{bin.count !== 1 ? 's' : ''}"
              ></div>
            {/each}
          </div>
        {:else}
          <!-- Named / staggered markers -->
          <div class="relative" style="height: {useStaggered ? '80px' : '48px'}">
            {#each responses as resp (resp.id)}
              {#if visibleMarkers.has(resp.id)}
                {@const isMe = resp.participantId === myParticipantId}
                {@const participant = getParticipant(resp.participantId)}
                {@const offset = useStaggered ? (markerOffsets.get(resp.id) ?? 0) : 0}
                <div
                  class="marker-drop absolute"
                  style="left: {resp.value * 100}%; top: {offset * 20}px;"
                  title={anonymous ? undefined : (participant?.displayName ?? 'Unknown')}
                >
                  <div
                    class="flex h-6 w-6 -translate-x-1/2 items-center justify-center rounded-full text-xs font-bold ring-2
                      {isMe
                      ? 'bg-indigo-500 text-white ring-indigo-300'
                      : 'bg-white/20 text-white ring-white/40 backdrop-blur-sm'}"
                  >
                    {#if !anonymous && groupSize <= 5 && participant}
                      {participant.displayName.charAt(0).toUpperCase()}
                    {:else}
                      ·
                    {/if}
                  </div>
                  {#if !anonymous && groupSize <= 5 && participant}
                    <div
                      class="absolute left-1/2 mt-1 -translate-x-1/2 whitespace-nowrap rounded bg-slate-800 px-1.5 py-0.5 text-xs text-slate-300"
                    >
                      {participant.displayName}
                    </div>
                  {/if}
                </div>
              {/if}
            {/each}
          </div>
        {/if}
      </div>

      <!-- Stats (done phase) -->
      {#if phase === 'done' && stats && groupSize <= 15}
        <div class="mt-4 flex justify-center gap-6 text-sm text-slate-500">
          <span>Responses: <span class="text-white">{stats.totalResponses}</span></span>
          <span>Avg: <span class="text-white">{formatValue(stats.average)}</span></span>
          <span>Spread: <span class="text-white">{stats.spreadLabel}</span></span>
        </div>
      {/if}

      <!-- Facilitator controls -->
      {#if phase === 'done' && isFacilitator}
        <div class="mt-8 flex justify-center gap-4">
          <button
            onclick={onNext}
            class="flex h-11 items-center gap-2 rounded-xl bg-indigo-600 px-6 font-medium text-white
              transition-all hover:bg-indigo-500 active:scale-[0.98]"
          >
            Next Round
            <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M9 5l7 7-7 7" />
            </svg>
          </button>
          <button
            onclick={onEnd}
            class="flex h-11 items-center gap-2 rounded-xl border border-slate-600 px-6 text-sm
              text-slate-300 transition-all hover:border-slate-500 hover:text-white"
          >
            End Session
          </button>
        </div>
      {:else if phase === 'done'}
        <p class="mt-8 text-center text-sm text-slate-500">
          Waiting for facilitator to advance…
        </p>
      {/if}
    </div>
  {/if}
</div>
