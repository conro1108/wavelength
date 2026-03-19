import type { LayoutServerLoad } from './$types';

export const load: LayoutServerLoad = async ({ request }) => {
  // Server-side layout load — no auth check here since Clerk runs client-side.
  // Individual protected routes handle redirects in +page.svelte onMount.
  return {};
};
