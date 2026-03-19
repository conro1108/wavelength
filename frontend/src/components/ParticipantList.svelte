<script lang="ts">
  import type { Participant } from '$lib/types';

  interface Props {
    participants: Participant[];
    facilitatorId?: string;
    myParticipantId: string | null;
  }

  let { participants, facilitatorId, myParticipantId }: Props = $props();

  function getInitials(name: string): string {
    return name
      .split(' ')
      .map((w) => w[0])
      .slice(0, 2)
      .join('')
      .toUpperCase();
  }

  const avatarColors = [
    'bg-indigo-500',
    'bg-pink-500',
    'bg-emerald-500',
    'bg-amber-500',
    'bg-cyan-500',
    'bg-violet-500',
    'bg-rose-500',
    'bg-teal-500'
  ];

  function colorForName(name: string): string {
    let hash = 0;
    for (let i = 0; i < name.length; i++) {
      hash = (hash * 31 + name.charCodeAt(i)) % avatarColors.length;
    }
    return avatarColors[hash];
  }
</script>

<div class="rounded-xl border border-slate-700/50 bg-slate-800/50 p-4">
  <div class="mb-3 flex items-center justify-between">
    <h3 class="text-sm font-medium text-slate-300">
      Participants
    </h3>
    <span class="text-xs text-slate-500">{participants.length}</span>
  </div>

  {#if participants.length === 0}
    <p class="py-4 text-center text-sm text-slate-500">No one here yet…</p>
  {:else}
    <ul class="flex flex-col gap-2" role="list" aria-label="Participants">
      {#each participants as participant (participant.id)}
        {@const isMe = participant.id === myParticipantId}
        {@const isFacilitator = participant.userId === facilitatorId}
        <li class="flex items-center gap-3">
          <!-- Avatar -->
          <div
            class="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white
              {colorForName(participant.displayName)}"
            aria-hidden="true"
          >
            {getInitials(participant.displayName)}
          </div>

          <!-- Name & badges -->
          <div class="min-w-0 flex-1">
            <div class="flex items-center gap-2">
              <span class="truncate text-sm font-medium text-white">
                {participant.displayName}
              </span>
              {#if isMe}
                <span class="shrink-0 rounded-full bg-indigo-500/20 px-1.5 py-0.5 text-xs text-indigo-300">
                  you
                </span>
              {/if}
              {#if isFacilitator}
                <span class="shrink-0 rounded-full bg-amber-500/20 px-1.5 py-0.5 text-xs text-amber-300">
                  host
                </span>
              {/if}
              {#if participant.isGuest}
                <span class="shrink-0 rounded-full bg-slate-700 px-1.5 py-0.5 text-xs text-slate-400">
                  guest
                </span>
              {/if}
            </div>
          </div>

          <!-- Online indicator -->
          <div
            class="h-2 w-2 shrink-0 rounded-full {participant.isOnline !== false ? 'bg-emerald-400' : 'bg-slate-600'}"
            title={participant.isOnline !== false ? 'Online' : 'Offline'}
            aria-label={participant.isOnline !== false ? 'Online' : 'Offline'}
          ></div>
        </li>
      {/each}
    </ul>
  {/if}
</div>
