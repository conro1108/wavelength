# Wavelength — Design Document

## Concept

Wavelength is a real-time team alignment tool inspired by the board game. A facilitator
creates a "session" with prompts (e.g., "How risky is this migration?" or "Pineapple on
pizza: abomination ↔ perfection"). Team members independently place their answer on a
continuous spectrum. Once everyone has answered (or a timer expires), results are revealed
simultaneously — showing where each person landed and how aligned (or hilariously
misaligned) the team is.

**Use cases:** retros, team-building, decision temperature checks, icebreakers, planning poker alternative.

## User Flows

### 1. Create Session
- Authenticated user clicks "New Session"
- Enters session name, adds prompts (each prompt has left-label, right-label, e.g., "Not risky ↔ Extremely risky")
- Can pick from prompt packs (pre-made fun/work prompt sets) or write custom
- Gets a shareable join code (6 chars, e.g., "VIBE42")

### 2. Join Session
- User enters join code on landing page (or clicks invite link)
- Must be authenticated (Clerk sign-in)
- Sees lobby with other participants, waiting for facilitator to start

### 3. Play Round
- Facilitator advances to next prompt
- All participants see the spectrum with left/right labels
- Each person drags a marker to their position (0-100 continuous)
- Live indicator shows "X of Y have answered" (no positions revealed)
- Facilitator clicks "Reveal" (or auto-reveal on timer)

### 4. Results
- All markers appear on the spectrum simultaneously with names
- Shows: average position, spread/standard deviation, outliers highlighted
- Optional: anonymous mode (shows distribution but not who said what)
- Facilitator advances to next prompt or ends session

### 5. Session Summary
- After all prompts: summary dashboard
- Most aligned prompt, most divisive prompt
- Per-person "alignment score" (how close to group average)
- Exportable (copy to clipboard as markdown)

## Data Model (Supabase/PostgreSQL)

```
users (managed by Clerk, synced via webhook)
  id          UUID PK
  clerk_id    TEXT UNIQUE
  display_name TEXT
  avatar_url  TEXT
  created_at  TIMESTAMPTZ

sessions
  id          UUID PK
  code        TEXT UNIQUE (6-char join code)
  name        TEXT
  created_by  UUID FK → users
  status      TEXT (lobby | active | completed)
  anonymous   BOOLEAN DEFAULT false
  created_at  TIMESTAMPTZ

prompts
  id          UUID PK
  session_id  UUID FK → sessions
  order_num   INT
  left_label  TEXT
  right_label TEXT

participants
  id          UUID PK
  session_id  UUID FK → sessions
  user_id     UUID FK → users
  joined_at   TIMESTAMPTZ

responses
  id          UUID PK
  prompt_id   UUID FK → prompts
  user_id     UUID FK → users
  value       FLOAT (0.0 to 1.0)
  submitted_at TIMESTAMPTZ
```

## API Design (Ktor REST + WebSocket)

### REST Endpoints
```
POST   /api/sessions              — Create session
GET    /api/sessions/:id          — Get session details
POST   /api/sessions/join         — Join by code { code: "VIBE42" }
GET    /api/sessions/:id/summary  — Get session summary/results
POST   /api/sessions/:id/prompts  — Add prompts (facilitator only)
```

### WebSocket: /api/sessions/:id/ws
Events (server → client):
- `participant_joined { user }`
- `round_started { prompt }`
- `response_count { count, total }`
- `round_revealed { responses[] }`
- `session_ended {}`

Events (client → server):
- `submit_response { promptId, value }`
- `advance_round {}` (facilitator only)
- `reveal {}` (facilitator only)
- `end_session {}` (facilitator only)

## Real-time Architecture

- **Upstash Redis** serves as the pub/sub backbone
- When a user submits a response, backend publishes to Redis channel `session:{id}`
- All WebSocket connections for that session subscribe to the channel
- Transient state (who's connected, response counts) lives in Redis
- Persistent state (responses, sessions) lives in Supabase

## Auth Flow

1. Frontend uses Clerk's SvelteKit SDK for sign-in/sign-up
2. Clerk issues JWT
3. Frontend sends JWT in Authorization header / WS connection params
4. Ktor backend verifies JWT using Clerk's JWKS endpoint
5. On first auth, backend syncs user to Supabase `users` table

## Frontend Pages (SvelteKit)

- `/` — Landing page + join code input
- `/sign-in`, `/sign-up` — Clerk auth pages
- `/dashboard` — User's sessions (created + participated)
- `/session/new` — Create session form
- `/session/[id]/lobby` — Waiting room
- `/session/[id]/play` — Active game view (spectrum UI)
- `/session/[id]/results` — Session summary

## UI Design Direction

- Clean, minimal, playful — think Linear meets a party game
- Spectrum is the hero element: a gradient bar with draggable thumb
- Soft gradients, rounded corners, subtle animations
- Results reveal has a satisfying "unveil" animation
- Mobile-first (people will use this on phones in meetings)
- Dark mode default, light mode available

## Tech Specifics

### Kotlin/Ktor Backend
- Ktor 2.x with Netty engine
- kotlinx.serialization for JSON
- Supabase Kotlin client (io.github.jan-tennert.supabase)
- Jedis or Lettuce for Upstash Redis
- JWKS-based JWT verification for Clerk tokens
- Gradle build with Kotlin DSL

### SvelteKit Frontend
- SvelteKit 2.x with adapter-node (for Render)
- TypeScript throughout
- Clerk SvelteKit SDK (@clerk/svelte)
- Tailwind CSS for styling
- Custom spectrum component with touch/mouse drag
- Native WebSocket client

### Deployment (Render)
- Backend: Docker-based web service (Kotlin fat JAR)
- Frontend: Node.js web service
- Environment variables for all secrets
