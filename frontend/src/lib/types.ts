// TypeScript types matching backend models

export type SessionStatus = 'lobby' | 'active' | 'completed';
export type RoundStatus = 'pending' | 'active' | 'revealed';

export interface User {
  id: string;
  clerkId: string;
  displayName: string;
  avatarUrl?: string;
  createdAt: string;
}

export interface Session {
  id: string;
  code: string;
  name: string;
  createdBy: string;
  facilitatorId: string;
  status: SessionStatus;
  anonymous: boolean;
  currentRoundId?: string;
  timerSeconds?: number;
  createdAt: string;
  prompts?: Prompt[];
  participantCount?: number;
}

export interface Prompt {
  id: string;
  sessionId: string;
  orderNum: number;
  leftLabel: string;
  rightLabel: string;
}

export interface Round {
  id: string;
  sessionId: string;
  promptId: string;
  prompt?: Prompt;
  status: RoundStatus;
  startedAt?: string;
  revealedAt?: string;
}

export interface Participant {
  id: string;
  sessionId: string;
  userId?: string;
  displayName: string;
  isGuest: boolean;
  joinedAt: string;
  isOnline?: boolean;
}

export interface Response {
  id: string;
  roundId: string;
  participantId: string;
  participant?: Participant;
  value: number; // 0.0 to 1.0
  submittedAt: string;
}

export interface RoundStats {
  average: number;
  spread: number;
  spreadLabel: string; // human-readable e.g. "tight", "moderate", "wide"
  min: number;
  max: number;
  count: number;
}

export interface SessionSummary {
  session: Session;
  rounds: RoundSummary[];
  mostAlignedRound?: RoundSummary;
  mostDivisiveRound?: RoundSummary;
}

export interface RoundSummary {
  round: Round;
  prompt: Prompt;
  responses: Response[];
  stats: RoundStats;
  userResponse?: Response;
  userAbsent: boolean;
}

// WebSocket event types (server → client)
export type ServerEvent =
  | StateSnapshotEvent
  | ParticipantJoinedEvent
  | RoundStartedEvent
  | ResponseCountEvent
  | RoundRevealedEvent
  | FacilitatorChangedEvent
  | SessionEndedEvent
  | ErrorEvent;

export interface StateSnapshotEvent {
  type: 'state_snapshot';
  round?: Round;
  participants: Participant[];
  responseCount: number;
  totalParticipants: number;
}

export interface ParticipantJoinedEvent {
  type: 'participant_joined';
  participant: Participant;
}

export interface RoundStartedEvent {
  type: 'round_started';
  prompt: Prompt;
  roundId: string;
}

export interface ResponseCountEvent {
  type: 'response_count';
  count: number;
  total: number;
}

export interface RoundRevealedEvent {
  type: 'round_revealed';
  responses: Response[];
  stats: RoundStats;
}

export interface FacilitatorChangedEvent {
  type: 'facilitator_changed';
  participantId: string;
}

export interface SessionEndedEvent {
  type: 'session_ended';
}

export interface ErrorEvent {
  type: 'error';
  message: string;
  code?: string;
}

// WebSocket message types (client → server)
export type ClientMessage =
  | SubmitResponseMessage
  | AdvanceRoundMessage
  | RevealMessage
  | EndSessionMessage;

export interface SubmitResponseMessage {
  type: 'submit_response';
  roundId: string;
  value: number;
}

export interface AdvanceRoundMessage {
  type: 'advance_round';
}

export interface RevealMessage {
  type: 'reveal';
}

export interface EndSessionMessage {
  type: 'end_session';
}

// API request/response types
export interface CreateSessionRequest {
  name: string;
  prompts: { leftLabel: string; rightLabel: string }[];
  anonymous?: boolean;
  timerSeconds?: number;
}

export interface JoinSessionRequest {
  code: string;
  displayName: string;
}

export interface JoinSessionResponse {
  participantId: string;
  sessionId: string;
  session: Session;
}

export interface WsTicketResponse {
  ticket: string;
}

// UI state types
export interface Toast {
  id: string;
  message: string;
  type: 'info' | 'success' | 'error' | 'warning';
  duration?: number;
}
