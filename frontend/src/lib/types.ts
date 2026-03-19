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

export interface SessionDetailResponse {
  session: Session;
  prompts: Prompt[];
  participants: Participant[];
  currentRound?: Round;
  responseCount: number;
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
  min: number;
  max: number;
  spreadLabel: string;
  totalResponses: number;
  abstainedCount: number;
}

export function getSpreadLabel(spread: number): string {
  if (spread < 0.1) return 'Tight consensus!';
  if (spread < 0.2) return 'Mostly aligned';
  if (spread < 0.35) return 'Some disagreement';
  return 'All over the place!';
}

export interface SessionSummary {
  session: Session;
  rounds: RoundSummary[];
  mostAlignedPrompt?: Prompt;
  mostDivisivePrompt?: Prompt;
  participantCount: number;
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
  session?: Session;
  round?: Round;
  prompt?: Prompt;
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

export interface RevealedResponse {
  id: string;
  participantId: string;
  displayName: string | null;
  value: number;
}

export interface RoundRevealedEvent {
  type: 'round_revealed';
  responses: RevealedResponse[];
  stats: RoundStats;
}

export interface FacilitatorChangedEvent {
  type: 'facilitator_changed';
  userId: string;
  participantId: string;
  displayName: string;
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
  prompts: { leftLabel: string; rightLabel: string; orderNum: number }[];
  anonymous?: boolean;
  timerSeconds?: number;
}

export interface JoinSessionRequest {
  code: string;
  displayName: string;
}

export interface JoinSessionResponse {
  participantId: string;
  participantToken: string;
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
