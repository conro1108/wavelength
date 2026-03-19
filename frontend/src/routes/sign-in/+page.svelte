<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { authStore } from '$lib/stores/auth';

  let container = $state<HTMLDivElement | null>(null);
  let mounted = $state(false);

  onMount(async () => {
    // Wait for Clerk to load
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
      clerk.mountSignIn(container, {
        redirectUrl: '/dashboard',
        signUpUrl: '/sign-up'
      });
    }
  });
</script>

<svelte:head>
  <title>Sign In — Wavelength</title>
</svelte:head>

<div class="flex flex-1 items-center justify-center px-4 py-16">
  <div class="w-full max-w-md">
    <div class="mb-8 text-center">
      <h1 class="text-2xl font-bold text-white">Welcome back</h1>
      <p class="mt-2 text-slate-400">Sign in to create and manage sessions</p>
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
      Don't have an account?{' '}
      <a href="/sign-up" class="text-indigo-400 transition-colors hover:text-indigo-300">
        Sign up
      </a>
    </p>
  </div>
</div>
