<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { authStore } from '$lib/stores/auth';

  let container = $state<HTMLDivElement | null>(null);
  let mounted = $state(false);

  onMount(async () => {
    let attempts = 0;
    while (!authStore.isLoaded && attempts < 50) {
      await new Promise((r) => setTimeout(r, 100));
      attempts++;
    }

    if (authStore.isSignedIn) {
      await goto('/dashboard');
      return;
    }

    mounted = true;
    const clerk = authStore.clerk;
    if (clerk && container) {
      clerk.mountSignUp(container, {
        redirectUrl: '/dashboard',
        signInUrl: '/sign-in'
      });
    }
  });
</script>

<svelte:head>
  <title>Sign Up — Wavelength</title>
</svelte:head>

<div class="flex flex-1 items-center justify-center px-4 py-16">
  <div class="w-full max-w-md">
    <div class="mb-8 text-center">
      <h1 class="text-2xl font-bold text-white">Create an account</h1>
      <p class="mt-2 text-slate-400">Start running team alignment sessions</p>
    </div>

    {#if !mounted}
      <div class="flex flex-col gap-3">
        {#each [1, 2, 3] as _}
          <div class="skeleton h-12 rounded-lg"></div>
        {/each}
      </div>
    {/if}

    <div bind:this={container}></div>

    <p class="mt-6 text-center text-sm text-slate-500">
      Already have an account?{' '}
      <a href="/sign-in" class="text-indigo-400 transition-colors hover:text-indigo-300">
        Sign in
      </a>
    </p>
  </div>
</div>
