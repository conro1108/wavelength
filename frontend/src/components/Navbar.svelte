<script lang="ts">
  import { page } from '$app/stores';
  import { authStore } from '$lib/stores/auth';

  const currentPath = $derived($page.url.pathname);
  let menuOpen = $state(false);

  async function handleSignOut() {
    menuOpen = false;
    await authStore.signOut();
  }
</script>

<header class="sticky top-0 z-30 border-b border-slate-800 bg-slate-900/80 backdrop-blur-sm">
  <div class="mx-auto flex h-14 max-w-5xl items-center justify-between px-4">
    <!-- Logo -->
    <a
      href="/"
      class="flex items-center gap-2 text-lg font-bold text-white transition-opacity hover:opacity-80"
    >
      <div class="h-6 w-16 overflow-hidden rounded-full">
        <div class="spectrum-gradient h-full w-full"></div>
      </div>
      <span>Wavelength</span>
    </a>

    <!-- Desktop nav -->
    <nav class="hidden items-center gap-1 sm:flex" aria-label="Main navigation">
      {#if authStore.isSignedIn}
        <a
          href="/dashboard"
          class="rounded-lg px-3 py-2 text-sm transition-colors
            {currentPath.startsWith('/dashboard')
            ? 'bg-slate-800 text-white'
            : 'text-slate-400 hover:text-white'}"
        >
          Dashboard
        </a>
        <a
          href="/session/new"
          class="rounded-lg px-3 py-2 text-sm transition-colors
            {currentPath === '/session/new'
            ? 'bg-slate-800 text-white'
            : 'text-slate-400 hover:text-white'}"
        >
          New Session
        </a>

        <!-- User menu -->
        <div class="relative ml-2">
          <button
            onclick={() => (menuOpen = !menuOpen)}
            class="flex h-9 w-9 items-center justify-center rounded-full bg-indigo-600 text-sm font-bold text-white
              transition-all hover:bg-indigo-500 focus-visible:ring-2 focus-visible:ring-indigo-400"
            aria-label="User menu"
            aria-expanded={menuOpen}
          >
            {authStore.displayName?.charAt(0).toUpperCase() ?? '?'}
          </button>

          {#if menuOpen}
            <div
              class="absolute right-0 top-full mt-2 w-48 rounded-xl border border-slate-700 bg-slate-800 py-1 shadow-xl"
              role="menu"
            >
              <div class="border-b border-slate-700 px-4 py-2.5">
                <p class="truncate text-sm font-medium text-white">{authStore.displayName}</p>
              </div>
              <button
                onclick={handleSignOut}
                class="flex w-full items-center gap-2 px-4 py-2.5 text-sm text-slate-300 transition-colors hover:bg-slate-700 hover:text-white"
                role="menuitem"
              >
                <svg class="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                  <path
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    d="M17 16l4-4m0 0l-4-4m4 4H7m6 4v1a3 3 0 01-3 3H6a3 3 0 01-3-3V7a3 3 0 013-3h4a3 3 0 013 3v1"
                  />
                </svg>
                Sign out
              </button>
            </div>
          {/if}
        </div>
      {:else}
        <a
          href="/sign-in"
          class="rounded-lg px-3 py-2 text-sm text-slate-400 transition-colors hover:text-white"
        >
          Sign in
        </a>
        <a
          href="/sign-up"
          class="ml-1 flex h-9 items-center rounded-lg bg-indigo-600 px-4 text-sm font-medium text-white
            transition-all hover:bg-indigo-500"
        >
          Sign up
        </a>
      {/if}
    </nav>

    <!-- Mobile menu button -->
    <button
      class="flex h-9 w-9 items-center justify-center rounded-lg text-slate-400 hover:text-white sm:hidden"
      onclick={() => (menuOpen = !menuOpen)}
      aria-label="Toggle menu"
      aria-expanded={menuOpen}
    >
      {#if menuOpen}
        <svg class="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
          <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
        </svg>
      {:else}
        <svg class="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
          <path stroke-linecap="round" stroke-linejoin="round" d="M4 6h16M4 12h16M4 18h16" />
        </svg>
      {/if}
    </button>
  </div>

  <!-- Mobile menu -->
  {#if menuOpen}
    <div class="border-t border-slate-800 bg-slate-900 px-4 py-3 sm:hidden">
      {#if authStore.isSignedIn}
        <div class="mb-3 border-b border-slate-800 pb-3">
          <p class="text-sm text-slate-400">Signed in as</p>
          <p class="font-medium text-white">{authStore.displayName}</p>
        </div>
        <nav class="flex flex-col gap-1">
          <a
            href="/dashboard"
            onclick={() => (menuOpen = false)}
            class="rounded-lg px-3 py-2.5 text-sm text-slate-300 hover:bg-slate-800 hover:text-white"
          >
            Dashboard
          </a>
          <a
            href="/session/new"
            onclick={() => (menuOpen = false)}
            class="rounded-lg px-3 py-2.5 text-sm text-slate-300 hover:bg-slate-800 hover:text-white"
          >
            New Session
          </a>
          <button
            onclick={handleSignOut}
            class="rounded-lg px-3 py-2.5 text-left text-sm text-slate-300 hover:bg-slate-800 hover:text-white"
          >
            Sign out
          </button>
        </nav>
      {:else}
        <nav class="flex flex-col gap-1">
          <a
            href="/sign-in"
            onclick={() => (menuOpen = false)}
            class="rounded-lg px-3 py-2.5 text-sm text-slate-300 hover:bg-slate-800 hover:text-white"
          >
            Sign in
          </a>
          <a
            href="/sign-up"
            onclick={() => (menuOpen = false)}
            class="rounded-lg px-3 py-2.5 text-sm font-medium text-indigo-400 hover:bg-slate-800 hover:text-indigo-300"
          >
            Sign up
          </a>
        </nav>
      {/if}
    </div>
  {/if}
</header>

<!-- Close menu on outside click -->
{#if menuOpen}
  <button
    class="fixed inset-0 z-20 cursor-default"
    onclick={() => (menuOpen = false)}
    tabindex="-1"
    aria-hidden="true"
  ></button>
{/if}
