import type {
  Session,
  Round,
  Participant,
  RevealedResponse,
  RoundStats,
  Prompt,
  ServerEvent,
  Toast
} from '../types';
import { WavelengthWebSocket, type ConnectionStatus } from '../websocket';
import { api } from '../api';
import { authStore } from './auth';

interface SessionState {
  session: Session | null;
  participants: Participant[];
  currentRound: Round | null;
  currentPrompt: Prompt | null;
  responseCount: number;
  totalParticipants: number;
  revealedResponses: RevealedResponse[] | null;
  revealedStats: RoundStats | null;
  myParticipantId: string | null;
  myResponse: number | null; // 0.0-1.0
  myResponseLocked: boolean;
  isFacilitator: boolean;
  wsStatus: ConnectionStatus;
  loading: boolean;
  error: string | null;
  toasts: Toast[];
}

function createSessionStore() {
  let ws: WavelengthWebSocket | null = null;

  let state = $state<SessionState>({
    session: null,
    participants: [],
    currentRound: null,
    currentPrompt: null,
    responseCount: 0,
    totalParticipants: 0,
    revealedResponses: null,
    revealedStats: null,
    myParticipantId: null,
    myResponse: null,
    myResponseLocked: false,
    isFacilitator: false,
    wsStatus: 'disconnected',
    loading: false,
    error: null,
    toasts: []
  });

  function handleEvent(event: ServerEvent): void {
    switch (event.type) {
      case 'state_snapshot': {
        if (event.session) {
          state.session = event.session;
        }
        state.participants = event.participants;
        state.currentRound = event.round ?? null;
        state.responseCount = event.responseCount;
        state.totalParticipants = event.totalParticipants;
        // Update prompt from event.prompt or round if available
        if (event.prompt) {
          state.currentPrompt = event.prompt;
        } else if (event.round?.prompt) {
          state.currentPrompt = event.round.prompt;
        }
        // Reset response state on reconnect if round changed
        if (event.round?.status === 'revealed') {
          // Keep existing revealed state
        }
        break;
      }

      case 'participant_joined': {
        const exists = state.participants.some((p) => p.id === event.participant.id);
        if (!exists) {
          state.participants = [...state.participants, event.participant];
          state.totalParticipants = state.participants.length;
        }
        break;
      }

      case 'round_started': {
        state.currentRound = {
          id: event.roundId,
          sessionId: state.session?.id ?? '',
          promptId: event.prompt.id,
          prompt: event.prompt,
          status: 'active'
        };
        state.currentPrompt = event.prompt;
        state.revealedResponses = null;
        state.revealedStats = null;
        state.myResponse = null;
        state.myResponseLocked = false;
        state.responseCount = 0;
        break;
      }

      case 'response_count': {
        state.responseCount = event.count;
        state.totalParticipants = event.total;
        break;
      }

      case 'round_revealed': {
        if (state.currentRound) {
          state.currentRound = { ...state.currentRound, status: 'revealed' };
        }
        state.revealedResponses = event.responses;
        state.revealedStats = event.stats;
        break;
      }

      case 'facilitator_changed': {
        if (state.session) {
          state.session = { ...state.session, facilitatorId: event.userId };
        }
        const myParticipant = state.participants.find((p) => p.id === state.myParticipantId);
        state.isFacilitator = myParticipant?.userId === event.userId;
        break;
      }

      case 'session_ended': {
        if (state.session) {
          state.session = { ...state.session, status: 'completed' };
        }
        break;
      }

      case 'error': {
        addToast(event.message, 'error');
        break;
      }
    }
  }

  async function joinSession(sessionId: string, participantId: string): Promise<void> {
    state.myParticipantId = participantId;
    state.loading = true;
    state.error = null;

    try {
      const detail = await api.getSession(sessionId);
      state.session = detail.session;

      // Determine if facilitator
      const myParticipant = detail.participants.find(
        (p) => p.id === participantId
      ) ?? (await api.getParticipants(sessionId)).find(
        (p) => p.id === participantId
      );
      state.myParticipant = myParticipant ?? null;
      state.isFacilitator = detail.session.facilitatorId === myParticipant?.userId;

      await connectWebSocket(sessionId, participantId);
    } catch (err) {
      state.error = err instanceof Error ? err.message : 'Failed to join session';
    } finally {
      state.loading = false;
    }
  }

  async function connectWebSocket(sessionId: string, participantId: string): Promise<void> {
    // Clean up existing connection
    if (ws) {
      ws.disconnect();
      ws = null;
    }

    const ticketFetcher = async (): Promise<string> => {
      if (authStore.isSignedIn) {
        const token = await authStore.getToken();
        if (token) {
          const resp = await api.getWsTicket(sessionId, token);
          return resp.ticket;
        }
      }
      const participantToken = sessionStorage.getItem(`participant_token_${sessionId}`);
      const resp = await api.getGuestWsTicket(participantId, participantToken!);
      return resp.ticket;
    };

    ws = new WavelengthWebSocket(sessionId, ticketFetcher);

    ws.onStatusChange((status) => {
      const previousStatus = state.wsStatus;
      state.wsStatus = status;
      if (status === 'reconnecting') {
        addToast('Connection lost. Reconnecting...', 'warning');
      } else if (status === 'connected' && previousStatus === 'reconnecting') {
        addToast('Reconnected!', 'success');
      }
    });

    ws.onEvent(handleEvent);

    await ws.connect();
  }

  function submitResponse(value: number): void {
    if (!ws || !state.currentRound) return;
    ws.send({ type: 'submit_response', roundId: state.currentRound.id, value });
    state.myResponse = value;
    state.myResponseLocked = true;
  }

  function unlockResponse(): void {
    state.myResponseLocked = false;
  }

  function reveal(): void {
    ws?.send({ type: 'reveal' });
  }

  function advanceRound(): void {
    ws?.send({ type: 'advance_round' });
  }

  function endSession(): void {
    ws?.send({ type: 'end_session' });
  }

  function addToast(message: string, type: Toast['type'] = 'info', duration = 4000): string {
    const id = crypto.randomUUID();
    state.toasts = [...state.toasts, { id, message, type, duration }];
    if (duration > 0) {
      setTimeout(() => removeToast(id), duration);
    }
    return id;
  }

  function removeToast(id: string): void {
    state.toasts = state.toasts.filter((t) => t.id !== id);
  }

  function reset(): void {
    if (ws) {
      ws.disconnect();
      ws = null;
    }
    state = {
      session: null,
      participants: [],
      currentRound: null,
      currentPrompt: null,
      responseCount: 0,
      totalParticipants: 0,
      revealedResponses: null,
      revealedStats: null,
      myParticipantId: null,
      myResponse: null,
      myResponseLocked: false,
      isFacilitator: false,
      wsStatus: 'disconnected',
      loading: false,
      error: null,
      toasts: []
    };
  }

  return {
    get session() { return state.session; },
    get participants() { return state.participants; },
    get currentRound() { return state.currentRound; },
    get currentPrompt() { return state.currentPrompt; },
    get responseCount() { return state.responseCount; },
    get totalParticipants() { return state.totalParticipants; },
    get revealedResponses() { return state.revealedResponses; },
    get revealedStats() { return state.revealedStats; },
    get myParticipantId() { return state.myParticipantId; },
    get myResponse() { return state.myResponse; },
    get myResponseLocked() { return state.myResponseLocked; },
    get isFacilitator() { return state.isFacilitator; },
    get wsStatus() { return state.wsStatus; },
    get loading() { return state.loading; },
    get error() { return state.error; },
    get toasts() { return state.toasts; },
    joinSession,
    submitResponse,
    unlockResponse,
    reveal,
    advanceRound,
    endSession,
    addToast,
    removeToast,
    reset
  };
}

export const sessionStore = createSessionStore();
