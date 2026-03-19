import type { ServerEvent, ClientMessage } from './types';

const WS_BASE = import.meta.env.VITE_WS_BASE_URL ?? 'ws://localhost:8080';

type EventHandler = (event: ServerEvent) => void;
type StatusHandler = (status: ConnectionStatus) => void;

export type ConnectionStatus = 'disconnected' | 'connecting' | 'connected' | 'reconnecting';

const BASE_BACKOFF_MS = 1000;
const MAX_BACKOFF_MS = 30_000;
const MAX_RETRIES = 10;

export class WavelengthWebSocket {
  private ws: WebSocket | null = null;
  private sessionId: string;
  private ticketFetcher: () => Promise<string>;
  private eventHandlers: Set<EventHandler> = new Set();
  private statusHandlers: Set<StatusHandler> = new Set();
  private retryCount = 0;
  private retryTimer: ReturnType<typeof setTimeout> | null = null;
  private intentionallyClosed = false;
  private status: ConnectionStatus = 'disconnected';

  constructor(sessionId: string, ticketFetcher: () => Promise<string>) {
    this.sessionId = sessionId;
    this.ticketFetcher = ticketFetcher;
  }

  async connect(): Promise<void> {
    this.intentionallyClosed = false;
    this.retryCount = 0;
    await this.attemptConnect();
  }

  private async attemptConnect(): Promise<void> {
    this.setStatus(this.retryCount === 0 ? 'connecting' : 'reconnecting');

    let ticket: string;
    try {
      ticket = await this.ticketFetcher();
    } catch (err) {
      console.error('[WS] Failed to fetch ticket:', err);
      this.scheduleReconnect();
      return;
    }

    const url = `${WS_BASE}/api/sessions/${this.sessionId}/ws?ticket=${encodeURIComponent(ticket)}`;

    try {
      this.ws = new WebSocket(url);
    } catch (err) {
      console.error('[WS] Failed to create WebSocket:', err);
      this.scheduleReconnect();
      return;
    }

    this.ws.onopen = () => {
      console.log('[WS] Connected');
      this.retryCount = 0;
      this.setStatus('connected');
    };

    this.ws.onmessage = (event: MessageEvent) => {
      let parsed: ServerEvent;
      try {
        const raw = JSON.parse(event.data as string);
        parsed = { type: raw.type, ...raw.payload } as ServerEvent;
      } catch {
        console.warn('[WS] Received non-JSON message:', event.data);
        return;
      }
      for (const handler of this.eventHandlers) {
        try {
          handler(parsed);
        } catch (err) {
          console.error('[WS] Event handler threw:', err);
        }
      }
    };

    this.ws.onerror = (event) => {
      console.error('[WS] Error:', event);
    };

    this.ws.onclose = (event) => {
      console.log(`[WS] Closed: code=${event.code} reason=${event.reason}`);
      this.ws = null;

      if (!this.intentionallyClosed) {
        this.scheduleReconnect();
      } else {
        this.setStatus('disconnected');
      }
    };
  }

  private scheduleReconnect(): void {
    if (this.intentionallyClosed) return;
    if (this.retryCount >= MAX_RETRIES) {
      console.error('[WS] Max retries reached');
      this.setStatus('disconnected');
      return;
    }

    const backoff = Math.min(BASE_BACKOFF_MS * 2 ** this.retryCount, MAX_BACKOFF_MS);
    const jitter = Math.random() * 500;
    const delay = backoff + jitter;

    console.log(`[WS] Reconnecting in ${Math.round(delay)}ms (attempt ${this.retryCount + 1})`);
    this.retryCount++;
    this.setStatus('reconnecting');

    this.retryTimer = setTimeout(() => {
      this.attemptConnect();
    }, delay);
  }

  send(message: ClientMessage): void {
    if (this.ws?.readyState === WebSocket.OPEN) {
      const { type, ...payload } = message;
      this.ws.send(JSON.stringify({ type, payload }));
    } else {
      console.warn('[WS] Cannot send — not connected');
    }
  }

  disconnect(): void {
    this.intentionallyClosed = true;
    if (this.retryTimer !== null) {
      clearTimeout(this.retryTimer);
      this.retryTimer = null;
    }
    if (this.ws) {
      this.ws.close(1000, 'Client disconnected');
      this.ws = null;
    }
    this.setStatus('disconnected');
  }

  onEvent(handler: EventHandler): () => void {
    this.eventHandlers.add(handler);
    return () => this.eventHandlers.delete(handler);
  }

  onStatusChange(handler: StatusHandler): () => void {
    this.statusHandlers.add(handler);
    return () => this.statusHandlers.delete(handler);
  }

  getStatus(): ConnectionStatus {
    return this.status;
  }

  private setStatus(status: ConnectionStatus): void {
    this.status = status;
    for (const handler of this.statusHandlers) {
      try {
        handler(status);
      } catch (err) {
        console.error('[WS] Status handler threw:', err);
      }
    }
  }
}
