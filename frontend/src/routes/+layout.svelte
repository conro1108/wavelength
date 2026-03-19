<script lang="ts">
  import '../app.css';
  import { onMount } from 'svelte';
  import { authStore } from '$lib/stores/auth';
  import { sessionStore } from '$lib/stores/session';
  import Navbar from '../components/Navbar.svelte';

  let { children } = $props();

  onMount(() => {
    authStore.init();
  });
</script>

<div class="flex min-h-dvh flex-col bg-slate-900 text-white">
  <Navbar />

  <main class="flex flex-1 flex-col">
    {@render children()}
  </main>

  <!-- Toast container -->
  <div
    class="pointer-events-none fixed right-4 bottom-4 z-50 flex flex-col gap-2"
    aria-live="polite"
    aria-label="Notifications"
  >
    {#each sessionStore.toasts as toast (toast.id)}
      <div
        class="toast-enter pointer-events-auto flex max-w-xs items-start gap-3 rounded-xl border px-4 py-3 shadow-lg backdrop-blur-sm
          {toast.type === 'error'
          ? 'border-red-500/30 bg-red-950/80 text-red-200'
          : toast.type === 'success'
            ? 'border-emerald-500/30 bg-emerald-950/80 text-emerald-200'
            : toast.type === 'warning'
              ? 'border-amber-500/30 bg-amber-950/80 text-amber-200'
              : 'border-indigo-500/30 bg-slate-800/90 text-slate-200'}"
      >
        <span class="mt-0.5 text-sm leading-snug">{toast.message}</span>
        <button
          class="ml-auto shrink-0 opacity-60 transition-opacity hover:opacity-100"
          onclick={() => sessionStore.removeToast(toast.id)}
          aria-label="Dismiss notification"
        >
          <svg
            class="h-4 w-4"
            fill="none"
            viewBox="0 0 24 24"
            stroke="currentColor"
            stroke-width="2"
          >
            <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
          </svg>
        </button>
      </div>
    {/each}
  </div>
</div>
