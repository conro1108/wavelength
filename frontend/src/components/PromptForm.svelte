<script lang="ts">
  interface PromptEntry {
    leftLabel: string;
    rightLabel: string;
    id: string;
  }

  interface Props {
    prompts: PromptEntry[];
  }

  let { prompts = $bindable() }: Props = $props();

  function addPrompt() {
    prompts = [...prompts, { leftLabel: '', rightLabel: '', id: crypto.randomUUID() }];
  }

  function removePrompt(id: string) {
    if (prompts.length <= 1) return;
    prompts = prompts.filter((p) => p.id !== id);
  }

  function moveUp(index: number) {
    if (index === 0) return;
    const copy = [...prompts];
    [copy[index - 1], copy[index]] = [copy[index], copy[index - 1]];
    prompts = copy;
  }

  function moveDown(index: number) {
    if (index === prompts.length - 1) return;
    const copy = [...prompts];
    [copy[index], copy[index + 1]] = [copy[index + 1], copy[index]];
    prompts = copy;
  }
</script>

<div class="flex flex-col gap-3">
  {#each prompts as prompt, i (prompt.id)}
    <div class="group relative flex items-start gap-2 rounded-xl border border-slate-700/50 bg-slate-800/50 p-3
      transition-colors hover:border-slate-600">
      <!-- Order controls -->
      <div class="flex flex-col gap-1 pt-1">
        <button
          type="button"
          onclick={() => moveUp(i)}
          disabled={i === 0}
          class="rounded p-0.5 text-slate-600 transition-colors hover:text-slate-400 disabled:opacity-20"
          aria-label="Move prompt up"
        >
          <svg class="h-3.5 w-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2.5">
            <path stroke-linecap="round" stroke-linejoin="round" d="M5 15l7-7 7 7" />
          </svg>
        </button>
        <span class="text-center text-xs text-slate-600">{i + 1}</span>
        <button
          type="button"
          onclick={() => moveDown(i)}
          disabled={i === prompts.length - 1}
          class="rounded p-0.5 text-slate-600 transition-colors hover:text-slate-400 disabled:opacity-20"
          aria-label="Move prompt down"
        >
          <svg class="h-3.5 w-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2.5">
            <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
          </svg>
        </button>
      </div>

      <!-- Labels -->
      <div class="flex flex-1 items-center gap-2">
        <input
          type="text"
          bind:value={prompt.leftLabel}
          placeholder="Left label"
          maxlength="60"
          class="flex-1 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white
            placeholder-slate-600 transition-colors focus:border-indigo-500 focus:outline-none"
          aria-label="Left label for prompt {i + 1}"
        />
        <span class="shrink-0 text-slate-500">↔</span>
        <input
          type="text"
          bind:value={prompt.rightLabel}
          placeholder="Right label"
          maxlength="60"
          class="flex-1 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white
            placeholder-slate-600 transition-colors focus:border-indigo-500 focus:outline-none"
          aria-label="Right label for prompt {i + 1}"
        />
      </div>

      <!-- Remove -->
      <button
        type="button"
        onclick={() => removePrompt(prompt.id)}
        disabled={prompts.length <= 1}
        class="mt-1 rounded p-1.5 text-slate-600 transition-colors hover:bg-red-950/50 hover:text-red-400
          disabled:opacity-20"
        aria-label="Remove prompt {i + 1}"
      >
        <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
          <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
        </svg>
      </button>
    </div>
  {/each}

  <button
    type="button"
    onclick={addPrompt}
    class="flex h-10 items-center justify-center gap-2 rounded-xl border border-dashed border-slate-600
      text-sm text-slate-400 transition-all hover:border-indigo-500/50 hover:text-indigo-400"
  >
    <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
      <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
    </svg>
    Add prompt
  </button>
</div>
