# Wavelength 〰

**Real-time team alignment, one spectrum at a time.**

A facilitator poses prompts on a spectrum (e.g., *"How risky is this migration?"* or *"Pineapple on pizza: abomination ↔ perfection"*). Team members place their answers independently. When everyone is locked in, results are revealed simultaneously — showing where each person landed and how aligned (or hilariously misaligned) the team actually is.

Useful for retros, planning poker alternatives, team-building, and decision temperature checks.

---

## Features

- **Guest join** — participants join by code with just a display name; no account required
- **Real-time WebSocket sync** — all state changes propagate instantly to every connected client
- **Spectrum UI** — continuous gradient bar with tap, drag, and full keyboard support (ARIA-compliant)
- **Simultaneous reveal** — 3-2-1 countdown with staggered marker drop animation and confetti for tight consensus
- **Prompt packs** — pre-made fun/work prompt sets, plus custom prompts and bulk import
- **Anonymous mode** — unlabeled dots, shuffled order, no per-person attribution
- **Auto-reveal timer** — server-side coroutine triggers reveal when all responses are in or the clock expires
- **Late join** — participants who join mid-session see the current prompt immediately
- **Facilitator transfer** — control can be handed off to any participant
- **Session summary** — most aligned/divisive prompts, exportable as markdown
- **Adaptive visualization** — named markers (≤5), staggered markers with tooltips (6–15), heatmap (16+)

---

## Tech Stack

| Layer | Technology |
|---|---|
| Backend | Kotlin 2.x + Ktor 2.3 (Netty engine) |
| Frontend | SvelteKit 2.x + Svelte 5 + TypeScript + Tailwind CSS |
| Auth | Clerk (JWKS-based JWT verification) |
| Database | Supabase (PostgreSQL + Realtime) |
| Deployment | Render (Docker) |

---

## Architecture

```
Browser (SvelteKit SSR)
    │
    ├── REST API ──────────────► Ktor (Netty)
    │                                │
    └── WebSocket ─────────────►     ├── AuthService  (Clerk JWKS)
                                     ├── SessionService
                                     ├── RoundService  (coroutine timers)
                                     ├── RealtimeService (Supabase Broadcast)
                                     └── Supabase PostgreSQL
```

- **Ktor** handles all REST routes and WebSocket connections in a single process
- **WebSocket auth** uses single-use, 30-second tickets — client exchanges a JWT (or guest participant ID) for a ticket, then connects with `?ticket=...`. Replay is impossible.
- **Broadcast** is done in-process via Supabase Realtime channels; no separate message broker required
- **SvelteKit** is deployed with `adapter-node` for SSR on Render
- **Supabase RLS** is configured but the Ktor backend uses the service role key, enforcing auth in application code

---

## Project Structure

```
wavelength/
├── DESIGN.md                        # Full product + architecture spec
├── backend/
│   ├── build.gradle.kts
│   ├── Dockerfile
│   └── src/main/kotlin/com/wavelength/
│       ├── Application.kt
│       ├── config/
│       │   └── AppConfig.kt         # Env var loading
│       ├── models/
│       │   └── Models.kt
│       ├── plugins/
│       │   ├── Routing.kt
│       │   ├── Security.kt          # Clerk JWT + ticket validation
│       │   └── Serialization.kt
│       ├── routes/
│       │   ├── HealthRoutes.kt
│       │   ├── SessionRoutes.kt
│       │   ├── UsersRoutes.kt
│       │   └── WebSocketRoutes.kt
│       └── services/
│           ├── AuthService.kt
│           ├── RealtimeService.kt
│           ├── RoundService.kt
│           └── SessionService.kt
└── frontend/
    ├── Dockerfile
    ├── package.json
    ├── svelte.config.js
    └── src/
        ├── components/
        │   ├── Spectrum.svelte      # Hero component — tap/drag/keyboard
        │   ├── RevealAnimation.svelte
        │   ├── ParticipantList.svelte
        │   ├── PromptForm.svelte
        │   ├── JoinCode.svelte
        │   └── Navbar.svelte
        ├── lib/
        │   ├── api.ts               # REST client
        │   ├── websocket.ts         # WS client with auto-reconnect
        │   ├── types.ts
        │   └── stores/
        │       ├── auth.ts
        │       └── session.ts
        └── routes/
            ├── +page.svelte         # Landing / join
            ├── dashboard/
            ├── session/
            │   ├── new/
            │   └── [id]/
            │       ├── lobby/
            │       ├── play/
            │       └── results/
            ├── sign-in/
            └── sign-up/
```

---

## Getting Started

### Prerequisites

- **JDK 17+** (for Ktor backend)
- **Node.js 20+** (for SvelteKit frontend)
- A [Supabase](https://supabase.com) project
- A [Clerk](https://clerk.com) application

### 1. Clone

```bash
git clone https://github.com/your-username/wavelength.git
cd wavelength
```

### 2. Set up Supabase

Run the SQL schema in your Supabase SQL editor. See the [Database Setup](#database-setup) section below.

### 3. Set up Clerk

1. Create a new application at [dashboard.clerk.com](https://dashboard.clerk.com)
2. Note your **Publishable Key** and **Secret Key**
3. Note your **JWKS URL** (found under API Keys → Advanced → JWKS Endpoint) and **Issuer** (the `iss` claim in Clerk JWTs, e.g. `https://clerk.your-domain.com`)

### 4. Backend

```bash
cd backend

# Set required environment variables
export SUPABASE_URL=https://your-project.supabase.co
export SUPABASE_KEY=your-service-role-key
export CLERK_JWKS_URL=https://your-clerk-domain/.well-known/jwks.json
export CLERK_ISSUER=https://your-clerk-domain
export FRONTEND_ORIGIN=http://localhost:5173  # optional, defaults to this

# Build
./gradlew shadowJar

# Run
java -jar build/libs/wavelength-backend-all.jar
# Server starts on port 8080 (set PORT env var to override)
```

### 5. Frontend

```bash
cd frontend

# Copy and fill in env vars
cp .env.example .env

npm install
npm run dev
# Dev server starts on http://localhost:5173
```

---

## Environment Variables

### Backend

| Variable | Required | Description |
|---|---|---|
| `SUPABASE_URL` | Yes | Your Supabase project URL |
| `SUPABASE_KEY` | Yes | Supabase service role key (bypasses RLS) |
| `CLERK_JWKS_URL` | Yes | Clerk JWKS endpoint for JWT verification |
| `CLERK_ISSUER` | Yes | Expected `iss` claim in Clerk JWTs |
| `PORT` | No | HTTP port (default: `8080`) |
| `FRONTEND_ORIGIN` | No | Allowed CORS origin (default: `http://localhost:5173`) |

### Frontend

| Variable | Required | Description |
|---|---|---|
| `VITE_CLERK_PUBLISHABLE_KEY` | Yes | Clerk publishable key (`pk_...`) |
| `CLERK_SECRET_KEY` | Yes | Clerk secret key (`sk_...`) — SSR only |
| `VITE_API_BASE_URL` | Yes | Backend base URL, no trailing slash |
| `VITE_WS_BASE_URL` | Yes | Backend WebSocket base URL (`ws://` or `wss://`) |
| `PUBLIC_APP_URL` | Yes | Frontend public URL (used for invite links) |

---

## Database Setup

<details>
<summary>Click to expand — full SQL schema</summary>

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
  facilitator_id    UUID NOT NULL REFERENCES users(id),
  status            TEXT NOT NULL DEFAULT 'lobby' CHECK (status IN ('lobby','active','completed')),
  anonymous         BOOLEAN DEFAULT false,
  current_round_id  UUID,                 -- FK added after rounds table
  timer_seconds     INT,                  -- NULL = no auto-reveal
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
  user_id      UUID REFERENCES users(id),        -- NULL for guests
  display_name TEXT NOT NULL,
  is_guest     BOOLEAN NOT NULL DEFAULT true,
  joined_at    TIMESTAMPTZ DEFAULT now(),
  UNIQUE(session_id, user_id),
  UNIQUE(session_id, display_name)
);
CREATE INDEX idx_participants_session ON participants(session_id);

-- Responses: one per participant per prompt
CREATE TABLE responses (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  round_id       UUID NOT NULL REFERENCES rounds(id) ON DELETE CASCADE,
  participant_id UUID NOT NULL REFERENCES participants(id) ON DELETE CASCADE,
  value          FLOAT NOT NULL CHECK (value >= 0.0 AND value <= 1.0),
  submitted_at   TIMESTAMPTZ DEFAULT now(),
  UNIQUE(round_id, participant_id)
);
CREATE INDEX idx_responses_round ON responses(round_id);
```

**Recommended RLS policies** (Ktor uses the service role key, so these protect direct client access):

- `responses` INSERT: only if `participant_id` matches the requester's participant record
- `responses` SELECT: only if `round.status = 'revealed'` OR the requester owns the response
- `sessions` UPDATE: only by `facilitator_id`

</details>

---

## Deployment

Both services are Dockerized and deploy to [Render](https://render.com).

### Backend (Render Web Service — Docker)

1. Create a new **Web Service**, connect your repo, set **Root Directory** to `backend`
2. Render will detect the `Dockerfile` automatically
3. Set all [backend environment variables](#backend) in the Render dashboard
4. Health check path: `GET /health`

### Frontend (Render Web Service — Docker)

1. Create a new **Web Service**, connect your repo, set **Root Directory** to `frontend`
2. Set all [frontend environment variables](#frontend) in the Render dashboard
3. Set `VITE_API_BASE_URL` and `VITE_WS_BASE_URL` to your backend Render URL

> **Note on free tier cold starts:** Render free tier services spin down after 15 minutes of inactivity. The first request after a cold start will be slow (~30s). This is an accepted MVP tradeoff. To mitigate: upgrade to Render Starter ($7/mo) or build a GraalVM native image.

---

## Contributing

1. Fork the repo and create a branch: `git checkout -b feature/your-feature`
2. Make your changes, keeping PRs focused and small
3. Run tests before submitting:
   - Backend: `./gradlew test` (from `backend/`)
   - Frontend: `npm run check` (from `frontend/`)
4. Open a pull request against `main` with a clear description of what changed and why

### Code conventions

- **Backend:** Kotlin idioms, Ktor plugin pattern, coroutines over threads; avoid blocking calls on the Netty event loop
- **Frontend:** Svelte 5 runes (`$state`, `$derived`, `$effect`) throughout; TypeScript strict mode; Tailwind utility classes only (no custom CSS unless unavoidable)
- **Both:** Keep auth logic in the service layer, not in route handlers

---

## License

MIT
