import type {
  Session,
  SessionDetailResponse,
  SessionSummary,
  JoinSessionRequest,
  JoinSessionResponse,
  CreateSessionRequest,
  WsTicketResponse,
  Participant,
  Prompt
} from './types';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080';

class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public code?: string
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(
  path: string,
  options: RequestInit & { token?: string } = {}
): Promise<T> {
  const { token, ...fetchOptions } = options;

  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(fetchOptions.headers as Record<string, string>)
  };

  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...fetchOptions,
    headers
  });

  if (!response.ok) {
    let message = `HTTP ${response.status}`;
    let code: string | undefined;
    try {
      const body = await response.json();
      message = body.message ?? body.error ?? message;
      code = body.code;
    } catch {
      // ignore parse error
    }
    throw new ApiError(response.status, message, code);
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return response.json();
}

export const api = {
  // Health
  health(): Promise<{ status: string }> {
    return request('/health');
  },

  // Sessions
  createSession(data: CreateSessionRequest, token: string): Promise<{ session: Session; participantId: string }> {
    return request('/api/sessions', {
      method: 'POST',
      body: JSON.stringify(data),
      token
    });
  },

  getSession(id: string, token?: string): Promise<SessionDetailResponse> {
    return request(`/api/sessions/${id}`, { token });
  },

  joinSession(data: JoinSessionRequest): Promise<JoinSessionResponse> {
    return request('/api/sessions/join', {
      method: 'POST',
      body: JSON.stringify(data)
    });
  },

  getSessionSummary(id: string, token?: string): Promise<SessionSummary> {
    return request(`/api/sessions/${id}/summary`, { token });
  },

  addPrompts(
    sessionId: string,
    prompts: { leftLabel: string; rightLabel: string; orderNum: number }[],
    token: string
  ): Promise<Prompt[]> {
    return request(`/api/sessions/${sessionId}/prompts`, {
      method: 'POST',
      body: JSON.stringify({ prompts }),
      token
    });
  },

  transferFacilitator(
    sessionId: string,
    participantId: string,
    token: string
  ): Promise<void> {
    return request(`/api/sessions/${sessionId}/transfer`, {
      method: 'POST',
      body: JSON.stringify({ newFacilitatorParticipantId: participantId }),
      token
    });
  },

  // WS Tickets
  getWsTicket(sessionId: string, token: string): Promise<WsTicketResponse> {
    return request('/api/ws-ticket', {
      method: 'POST',
      body: JSON.stringify({ sessionId }),
      token
    });
  },

  getGuestWsTicket(participantId: string, participantToken: string): Promise<WsTicketResponse> {
    return request('/api/ws-ticket/guest', {
      method: 'POST',
      body: JSON.stringify({ participantId, participantToken })
    });
  },

  getUserSessions(token: string): Promise<Session[]> {
    return request('/api/sessions', { token });
  },

  upsertUser(displayName: string, token: string, avatarUrl?: string): Promise<any> {
    return request('/api/users/me', {
      method: 'POST',
      body: JSON.stringify({ displayName, avatarUrl }),
      token
    });
  },

  // Participants
  getParticipants(sessionId: string, token?: string): Promise<Participant[]> {
    return request(`/api/sessions/${sessionId}/participants`, { token });
  }
};

export { ApiError };
