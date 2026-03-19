<script lang="ts">
  interface Props {
    value?: string;
    disabled?: boolean;
  }

  let { value = $bindable(''), disabled = false }: Props = $props();

  // 6 individual character slots for the join code
  let chars = $state<string[]>(['', '', '', '', '', '']);
  let inputs = $state<(HTMLInputElement | null)[]>(new Array(6).fill(null));

  // Sync value → chars (value is the source of truth)
  $effect(() => {
    const upper = value.toUpperCase().replace(/[^A-Z0-9]/g, '');
    const padded = upper.padEnd(6, '').slice(0, 6);
    if (padded !== chars.join('')) {
      chars = padded.split('');
    }
  });

  function handleInput(index: number, e: Event) {
    const input = e.target as HTMLInputElement;
    const raw = input.value.toUpperCase().replace(/[^A-Z0-9]/g, '');

    if (raw.length === 0) {
      const newChars = [...chars];
      newChars[index] = '';
      value = newChars.join('');
      return;
    }

    // Handle paste of full code
    if (raw.length > 1) {
      const combined = raw.slice(0, 6);
      value = combined.padEnd(6, '').slice(0, 6);
      // Focus last filled or next empty
      const nextFocus = Math.min(combined.length, 5);
      inputs[nextFocus]?.focus();
      return;
    }

    const newChars = [...chars];
    newChars[index] = raw;
    value = newChars.join('');
    if (index < 5) {
      inputs[index + 1]?.focus();
    }
  }

  function handleKeyDown(index: number, e: KeyboardEvent) {
    if (e.key === 'Backspace' && !chars[index] && index > 0) {
      e.preventDefault();
      const newChars = [...chars];
      newChars[index - 1] = '';
      value = newChars.join('');
      inputs[index - 1]?.focus();
    } else if (e.key === 'ArrowLeft' && index > 0) {
      inputs[index - 1]?.focus();
    } else if (e.key === 'ArrowRight' && index < 5) {
      inputs[index + 1]?.focus();
    }
  }

  function handlePaste(e: ClipboardEvent) {
    e.preventDefault();
    const pasted = (e.clipboardData?.getData('text') ?? '')
      .toUpperCase()
      .replace(/[^A-Z0-9]/g, '')
      .slice(0, 6);
    value = pasted.padEnd(6, '').slice(0, 6);
    const nextFocus = Math.min(pasted.length, 5);
    inputs[nextFocus]?.focus();
  }
</script>

<div class="flex gap-2" role="group" aria-label="6-character session code">
  {#each chars as char, i}
    <input
      bind:this={inputs[i]}
      type="text"
      inputmode="text"
      maxlength="6"
      value={char}
      {disabled}
      class="h-12 w-full rounded-lg border text-center font-mono text-lg font-bold uppercase tracking-widest
        transition-colors focus:outline-none
        {char
        ? 'border-indigo-500 bg-slate-800 text-white'
        : 'border-slate-700 bg-slate-800 text-slate-400'}
        focus:border-indigo-400 focus:ring-1 focus:ring-indigo-400/50
        disabled:cursor-not-allowed disabled:opacity-50"
      autocomplete="off"
      autocorrect="off"
      spellcheck="false"
      aria-label="Code character {i + 1}"
      oninput={(e) => handleInput(i, e)}
      onkeydown={(e) => handleKeyDown(i, e)}
      onpaste={handlePaste}
    />
  {/each}
</div>
