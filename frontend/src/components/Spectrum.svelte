<script lang="ts">
  interface Props {
    leftLabel: string;
    rightLabel: string;
    value?: number;
    locked?: boolean;
    disabled?: boolean;
    onLockIn?: () => void;
    onUnlock?: () => void;
  }

  let {
    leftLabel,
    rightLabel,
    value = $bindable(0.5),
    locked = false,
    disabled = false,
    onLockIn,
    onUnlock
  }: Props = $props();

  let trackEl = $state<HTMLDivElement | null>(null);
  let dragging = $state(false);
  let showTooltip = $state(false);

  const STEP = 0.01;
  const LARGE_STEP = 0.1;

  function clamp(v: number): number {
    return Math.max(0, Math.min(1, v));
  }

  function valueFromPointer(e: PointerEvent): number {
    if (!trackEl) return value;
    const rect = trackEl.getBoundingClientRect();
    return clamp((e.clientX - rect.left) / rect.width);
  }

  function onPointerDown(e: PointerEvent) {
    if (locked || disabled) return;
    e.preventDefault();
    dragging = true;
    showTooltip = true;
    value = valueFromPointer(e);
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  }

  function onPointerMove(e: PointerEvent) {
    if (!dragging || locked || disabled) return;
    value = valueFromPointer(e);
  }

  function onPointerUp(_e: PointerEvent) {
    dragging = false;
    showTooltip = false;
  }

  function onKeyDown(e: KeyboardEvent) {
    if (locked || disabled) return;
    let handled = true;
    switch (e.key) {
      case 'ArrowRight':
      case 'ArrowUp':
        value = clamp(value + STEP);
        break;
      case 'ArrowLeft':
      case 'ArrowDown':
        value = clamp(value - STEP);
        break;
      case 'PageUp':
        value = clamp(value + LARGE_STEP);
        break;
      case 'PageDown':
        value = clamp(value - LARGE_STEP);
        break;
      case 'Home':
        value = 0;
        break;
      case 'End':
        value = 1;
        break;
      default:
        handled = false;
    }
    if (handled) e.preventDefault();
  }

  const percent = $derived(Math.round(value * 100));
  const thumbLeft = $derived(`${value * 100}%`);
</script>

<div class="select-none">
  <!-- Labels -->
  <div class="mb-2 flex justify-between text-sm font-medium text-slate-400">
    <span class="max-w-[45%] truncate">{leftLabel}</span>
    <span class="max-w-[45%] truncate text-right">{rightLabel}</span>
  </div>

  <!-- Track -->
  <div
    bind:this={trackEl}
    class="relative h-12 cursor-pointer rounded-full {locked ? 'cursor-default' : disabled ? 'cursor-not-allowed' : 'cursor-grab active:cursor-grabbing'}"
    style="touch-action: none;"
    role="slider"
    tabindex={disabled ? -1 : 0}
    aria-valuemin={0}
    aria-valuemax={100}
    aria-valuenow={percent}
    aria-valuetext="{percent}% — between {leftLabel} and {rightLabel}"
    aria-label="Spectrum slider: {leftLabel} to {rightLabel}"
    aria-disabled={disabled}
    onpointerdown={onPointerDown}
    onpointermove={onPointerMove}
    onpointerup={onPointerUp}
    onpointercancel={onPointerUp}
    onkeydown={onKeyDown}
    onfocus={() => (showTooltip = true)}
    onblur={() => { if (!dragging) showTooltip = false; }}
  >
    <!-- Gradient bar -->
    <div class="absolute inset-y-3 inset-x-0 overflow-hidden rounded-full">
      <div class="spectrum-gradient h-full w-full opacity-70"></div>
    </div>

    <!-- Thumb -->
    <div
      class="absolute top-1/2 -translate-x-1/2 -translate-y-1/2 transition-transform
        {locked ? 'scale-110' : dragging ? 'scale-125' : 'scale-100'}"
      style="left: {thumbLeft}"
    >
      <!-- Pulse ring when locked -->
      {#if locked}
        <div class="absolute inset-0 animate-ping rounded-full bg-indigo-400/30"></div>
      {/if}

      <div
        class="relative flex h-8 w-8 items-center justify-center rounded-full shadow-lg ring-2
          {locked
          ? 'bg-indigo-500 ring-indigo-300'
          : 'bg-white ring-white/50 hover:ring-white'}"
      >
        {#if locked}
          <svg
            class="h-4 w-4 text-white"
            fill="none"
            viewBox="0 0 24 24"
            stroke="currentColor"
            stroke-width="2.5"
          >
            <path stroke-linecap="round" stroke-linejoin="round" d="M5 13l4 4L19 7" />
          </svg>
        {:else}
          <div class="flex gap-0.5">
            <div class="h-3 w-0.5 rounded-full bg-slate-400"></div>
            <div class="h-3 w-0.5 rounded-full bg-slate-400"></div>
            <div class="h-3 w-0.5 rounded-full bg-slate-400"></div>
          </div>
        {/if}
      </div>

      <!-- Floating tooltip -->
      {#if showTooltip && !locked}
        <div
          class="absolute bottom-full left-1/2 mb-2 -translate-x-1/2 rounded-lg bg-slate-800 px-2.5 py-1
            text-xs font-semibold text-white shadow-lg ring-1 ring-slate-700 whitespace-nowrap"
          aria-hidden="true"
        >
          {percent}%
          <div
            class="absolute top-full left-1/2 -translate-x-1/2 border-4 border-transparent border-t-slate-800"
          ></div>
        </div>
      {/if}
    </div>
  </div>

  <!-- Lock In / Change button -->
  <div class="mt-4 flex justify-center">
    {#if locked}
      <div class="flex items-center gap-3">
        <div class="flex items-center gap-2 text-sm text-emerald-400">
          <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
            <path stroke-linecap="round" stroke-linejoin="round" d="M5 13l4 4L19 7" />
          </svg>
          Locked in at {percent}%
        </div>
        <button
          onclick={onUnlock}
          class="text-xs text-slate-500 underline transition-colors hover:text-slate-300"
        >
          Change
        </button>
      </div>
    {:else}
      <button
        onclick={onLockIn}
        disabled={disabled}
        class="flex h-11 items-center gap-2 rounded-xl bg-indigo-600 px-8 font-semibold
          text-white transition-all hover:bg-indigo-500 active:scale-[0.98]
          disabled:cursor-not-allowed disabled:opacity-50"
      >
        <svg class="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
          <path
            stroke-linecap="round"
            stroke-linejoin="round"
            d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z"
          />
        </svg>
        Lock In
      </button>
    {/if}
  </div>
</div>
