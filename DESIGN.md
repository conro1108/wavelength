# Wavelength — Design Document (v2)

## Concept

Wavelength is a real-time team alignment tool inspired by the board game. A facilitator
creates a "session" with prompts (e.g., "How risky is this migration?" or "Pineapple on
pizza: abomination ↔ perfection"). Team members independently place their answer on a
continuous spectrum. Once everyone has answered (or a timer expires), results are revealed
simultaneously — showing where each person landed and how aligned (or hilariously
misaligned) the team is.

**Use cases:** retros, team-building, decision temperature checks, icebreakers, planning poker alternative.

---

## User Flows

### 1. Create Session (Authenticated Users Only)
- Authenticated user clicks "New Session"
- Enters session name, adds prompts (each prompt has left-label, right-label)
- Can pick from prompt packs (pre-made fun/work prompt sets) or write custom
- Bulk import: paste a newline-separated list of "left | right" prompt pairs
- Recommended range: 5-15 prompts (warning shown if >15)
- Preview mode: facilitator can test-drag on their own prompts before going live
- Gets a shareable join code (6 chars, e.g., "VIBE42") and invite link

### 2. Join Session (Guest-Friendly)
- User enters join code on landing page (or clicks invite link)
- **Guest flow (default):** Enter a display name — no account required
- **Authenticated flow:** Sign in with Clerk for persistent history/dashboard
- Sees lobby with other participants, waiting for facilitator to start
- **Late join:** Allowed while session is active. Late joiners see the current prompt
  and can answer if it hasn't been revealed yet. Past prompts show "You weren't here."

### 3. Play Round
- Facilitator advances to next prompt
- All participants see the spectrum with left/right labels
- **Interaction:** Tap anywhere on the bar to place marker, then fine-tune with drag.
  Floating label appears above touch point showing position. `touch-action: none` on
  spectrum container prevents scroll conflicts.
- Explicit **"Lock In"** button — marker pulses, button shows checkmark. Answer is
  editable until reveal (tap "Change" to unlock).
- Live indicator shows "X of Y have answered" (no positions revealed)
- Facilitator clicks "Reveal" or auto-reveal triggers (server-side timer, configurable)

### 4. Results (The Hero Moment)
- **Reveal choreography:**
  1. 3-2-1 countdown with screen dimming
  2. Markers drop onto spectrum staggered (100ms apart) with bounce animation
  3. Tight alignment (<15% spread) triggers confetti + "You're on the same wavelength!"
  4. Optional sound effects (woosh, chime, boing) — mutable
- **Adaptive visualization by group size:**
  - 2-5 people: Named markers directly on spectrum
  - 6-15 people: Markers with staggered vertical positions, names in tooltips
  - 16+ people: Heatmap/histogram distribution, individual positions on hover
- **Narrative summary** above stats: "Tight consensus!" or "Wild disagreement!"
- Stats shown as tertiary info: average, spread (human-readable, not raw std dev)
- **Anonymous mode:** Unlabeled dots, shuffled order, no per-person attribution
- Facilitator advances to next prompt or ends session

### 5. Session Summary
- After all prompts: summary dashboard
- Most aligned prompt, most divisive prompt
- **"Unique Perspective" indicator** (distance from median) — framed neutrally, not as a score
- Rounds where user was absent marked "You weren't here"
- Exportable (copy to clipboard as markdown)

### 6. Error / Edge States
- **WebSocket disconnect:** Toast notification "Reconnecting...", auto-reconnect with
  state snapshot on rejoin (server sends current round state on new connection)
- **Invalid/expired join code:** Friendly error with "Check the code and try again"
- **Facilitator disconnect:** If disconnected >30s after all responses are in, auto-reveal.
  Facilitator can transfer control to any participant. On reconnect, facilitator resumes.
- **Timer expiry without submission:** User marked as "abstained" — excluded from stats,
  shown as empty slot on spectrum
- **Loading states:** Skeleton UI during transitions between lobby→play→reveal
- **Empty states:** Dashboard with no sessions shows "Create your first session" CTA

---

## Data Model (Supabase/PostgreSQL)

```sql
-- Users: authenticated users only (facilitators, optionally participants)
CREATE TABLE users (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  clerk_id     TEXT UNIQUE NOT NULL,
  display_name TEXT NOT NULL,
  avatar_url   TEXT,
  created_at   TIMESTAMPTZ DEFAULT now()
);

-- Sessions
CREATE TABLE sessions (
  id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  code              TEXT UNIQUE NOT NULL,  -- 6-char join code
  name              TEXT NOT NULL,
  created_by        UUID NOT NULL REFERENCES users(id),
  facilitator_id    UUID NOT NULL REFERENCES users(id),  -- can be transferred
  status            TEXT NOT NULL DEFAULT 'lobby' CHECK (status IN ('lobby','active','completed')),
  anonymous         BOOLEAN DEFAULT false,
  current_round_id  UUID,  -- FK added after rounds table created
  timer_seconds     INT,   -- NULL = no auto-reveal
  created_at        TIMESTAMPTZ DEFAULT now()
);

-- Prompts
CREATE TABLE prompts (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  session_id  UUID NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
  order_num   INT NOT NULL,
  left_label  TEXT NOT NULL,
  right_label TEXT NOT NULL,
  UNIQUE(session_id, order_num)
);
CREATE INDEX idx_prompts_session ON prompts(session_id, order_num);

-- Rounds: explicit round lifecycle tracking
CREATE TABLE rounds (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  session_id  UUID NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
  prompt_id   UUID NOT NULL REFERENCES prompts(id) ON DELETE CASCADE,
  status      TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','active','revealed')),
  started_at  TIMESTAMPTZ,
  revealed_at TIMESTAMPTZ
);
ALTER TABLE sessions ADD CONSTRAINT fk_current_round
  FOREIGN KEY (current_round_id) REFERENCES rounds(id);

-- Participants: supports both guests and authenticated users
CREATE TABLE participants (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  session_id   UUID NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
  user_id      UUID REFERENCES users(id),         -- NULL for guests
  display_name TEXT NOT NULL,                       -- always set (from Clerk or guest input)
  is_guest     BOOLEAN NOT NULL DEFAULT true,
  joined_at    TIMESTAMPTZ DEFAULT now(),
  UNIQUE(session_id, user_id),                      -- one entry per authenticated user per session
  UNIQUE(session_id, display_name)                  -- no duplicate names in a session
);
CREATE INDEX idx_participants_session ON participants(session_id);

-- Responses: one per participant per prompt
CREATE TABLE responses (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  round_id       UUID NOT NULL REFERENCES rounds(id) ON DELETE CASCADE,
  participant_id UUID NOT NULL REFERENCES participants(id) ON DELETE CASCADE,
  value          FLOAT NOT NULL CHECK (value >= 0.0 AND value <= 1.0),
  submitted_at   TIMESTAMPTZ DEFAULT now(),
  UNIQUE(round_id, participant_id)  -- one response per person per round
);
CREATE INDEX idx_responses_round ON responses(round_id);
```

**Row-Level Security (RLS):**
- `responses` INSERT: only if `participant_id` matches the authenticated user's participant record
- `responses` SELECT: only if the corresponding `round.status = 'revealed'` OR the requester is the response owner
- `sessions` UPDATE: only by `facilitator_id`
- All tables: service role key used by Ktor backend bypasses RLS (backend enforces auth)

---

## API Design (Ktor REST + WebSocket)

### REST Endpoints
```
GET    /health                     — Health check (verifies Supabase connectivity)
POST   /api/sessions               — Create session (auth required)
GET    /api/sessions/:id           — Get session details + current round state
POST   /api/sessions/join          — Join by code { code, displayName } (guest or auth)
GET    /api/sessions/:id/summary   — Get session summary/results
POST   /api/sessions/:id/prompts   — Add prompts (facilitator only)
POST   /api/sessions/:id/transfer  — Transfer facilitator role (facilitator only)
POST   /api/ws-ticket              — Exchange JWT for short-lived WS ticket (auth users)
POST   /api/ws-ticket/guest        — Get WS ticket for guest { participantId }
```

### WebSocket Auth (Ticket-Based)
1. Client calls `POST /api/ws-ticket` with JWT (or `/api/ws-ticket/guest` with participant ID)
2. Server generates a short-lived opaque ticket (UUID, 30s TTL, stored in memory)
3. Client connects to `ws://.../api/sessions/:id/ws?ticket=XXXXX`
4. Server validates ticket, associates connection with participant, deletes ticket
5. Ticket is single-use — replay is impossible

### WebSocket Events
Server → Client:
- `state_snapshot { round, participants, responseCount }` — sent on connect/reconnect
- `participant_joined { participant }`
- `round_started { prompt, roundId }`
- `response_count { count, total }`
- `round_revealed { responses[], stats }` — responses shuffled in anonymous mode
- `facilitator_changed { participantId }`
- `session_ended {}`

Client → Server:
- `submit_response { roundId, value }`
- `advance_round {}` (facilitator only — server verifies `facilitator_id`)
- `reveal {}` (facilitator only)
- `end_session {}` (facilitator only)

**Facilitator verification:** On every facilitator-only message, server checks
`session.facilitator_id == participant.user_id`. Non-facilitator messages are
rejected with an error event.

---

## Real-time Architecture

- **Supabase Realtime** (Broadcast + Presence) replaces Upstash Redis
- Ktor backend uses Supabase Realtime client to broadcast events to session channels
- Presence tracking gives us "who's online" for free
- Response flow: submit → write to Supabase → broadcast `response_count` update
- Reveal flow: facilitator triggers → server verifies all responses committed →
  server updates round status to 'revealed' → broadcasts `round_revealed` with all responses
- **Reconnection:** On WS reconnect, server sends `state_snapshot` with current round,
  participant list, and response count — client can rebuild UI from this
- **Auto-reveal timer:** Server-side coroutine per active round. If `timer_seconds` is set
  and all responses are in (or timer expires), server auto-reveals. Timer survives
  facilitator disconnect.

---

## Auth Flow

### Authenticated Users (Facilitators + Optional Participants)
1. Frontend uses Clerk's SvelteKit SDK for sign-in/sign-up
2. Clerk issues JWT
3. Frontend sends JWT to `POST /api/ws-ticket` to get WebSocket ticket
4. Ktor backend verifies JWT using Clerk's JWKS endpoint (cached)
5. On first auth, backend upserts user to Supabase `users` table

### Guest Participants
1. User enters display name on join page
2. Frontend calls `POST /api/sessions/join` with `{ code, displayName }` — no auth
3. Backend creates `participants` record with `is_guest=true`, returns participant ID
4. Frontend calls `POST /api/ws-ticket/guest` with participant ID to get WS ticket
5. Guest can upgrade to authenticated user post-session ("Sign in to save history")

**Rate limiting:** All endpoints rate-limited (10 req/s per IP on join, 30 req/s on general).
Join endpoint specifically limited to prevent code enumeration.

---

## Frontend Pages (SvelteKit)

- `/` — Landing page + join code input + guest name entry
- `/sign-in`, `/sign-up` — Clerk auth pages
- `/dashboard` — User's sessions (created + participated) — auth required
- `/session/new` — Create session form with preview mode — auth required
- `/session/[id]/lobby` — Waiting room (works for guests)
- `/session/[id]/play` — Active game view (spectrum UI)
- `/session/[id]/results` — Session summary

---

## UI Design Direction

- Clean, minimal, playful — think Linear meets a party game
- Spectrum is the hero element: gradient bar with draggable/tappable thumb
- Floating label above thumb on touch showing current position
- Soft gradients, rounded corners, subtle animations
- Results reveal is choreographed (countdown → staggered drop → narrative)
- Mobile-first: generous touch targets (44px minimum), no scroll conflicts
- Dark mode default, light mode available
- **Accessibility:** Spectrum has `role="slider"` with full ARIA attributes,
  keyboard operable (arrow keys for fine adjustment, Home/End for extremes),
  `aria-live` regions for response count updates, text alternatives for all visualizations

---

## Tech Specifics

### Kotlin/Ktor Backend
- Ktor 2.x with Netty engine
- kotlinx.serialization for JSON
- Supabase Kotlin client (io.github.jan-tennert.supabase) — includes Realtime
- JWKS-based JWT verification for Clerk tokens (jose4j library)
- Gradle build with Kotlin DSL
- Fat JAR deployment via Shadow plugin
- `GET /health` verifies Supabase connection

### SvelteKit Frontend
- SvelteKit 2.x with adapter-node (for Render)
- TypeScript throughout
- Clerk SvelteKit SDK (@clerk/svelte)
- Tailwind CSS for styling
- Custom spectrum component with tap + drag + keyboard support
- Native WebSocket client with auto-reconnect

### Deployment (Render)
- Backend: Docker-based web service (Kotlin fat JAR)
- Frontend: Node.js web service
- Environment variables for all secrets
- Health check endpoint: `GET /health`
- **Cold start mitigation:** Render free tier spins down after 15min. Accepted tradeoff
  for MVP. Future: GraalVM native image or upgrade to Starter tier ($7/mo).

### Free Tier Limits (Monitored)
- **Clerk:** 10,000 MAU (sufficient for team tool, monitor if viral)
- **Supabase:** 500MB database, pauses after 7 days inactivity, 60 concurrent PG connections
- **Render:** Free web services spin down, 750 hours/month
- **Session cleanup:** Completed sessions older than 90 days auto-deleted via scheduled job
