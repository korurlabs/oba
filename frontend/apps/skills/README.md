# Skills web

The web app of Skills, the agents log of Claude Code sessions, in
`projects/oba/frontend/apps/skills/`, a member of the Oba frontend workspace. It
shows one tile per session and, per session, which subagents ran, which skills
they loaded and what they left behind. It also lists the organization's machines
with their Claude subscription usage, and the repositories it delivers to, which
an owner connects by their git remote.

The app is a Next.js server. Users sign in through Keycloak (realm `sensey`,
client `oba`), and every page reads the Oba API under `/skills/...` with the
user's bearer token and the chosen organization in `X-Organization-ID`. Users,
organizations and members belong to the Oba platform: Skills reads them from
`/users/me` and `/organizations/{id}/members` and manages none of them; the
organization pages are in Ulak (`ULAK_URL`, read at run time). The `skills` CLI records the sessions and sends
them to that API. The interface is in English and has no dark mode.

## Development

```bash
cd projects/oba/frontend
bun install
cd apps/skills
kagi run -- bun run dev
```

The app then runs at <http://localhost:3014>. It needs the local Keycloak
(:8086) and the Oba backend (:8080). Its config comes only from the Kagi app
`/oba/skills`, environment `local`, through this directory's `kagi.yaml`.

## Build

```bash
bun run build
bun run start
```

`bun run build` writes the standalone server into `.next/standalone/`, which the
workspace `Dockerfile` runs with `APP_NAME=skills`. `bun run start` serves the build on port 3014.

## Checks

```bash
bun run typecheck   # TypeScript, strict
bun run lint        # ESLint
bun run test        # bun test
bun run format      # Prettier
bun run format:check
```

## Layout

| Directory            | Contents                                                      |
| -------------------- | ------------------------------------------------------------- |
| `app/`               | Routes and pages (App Router)                                 |
| `proxy.ts`           | Sends signed-out visitors to the sign-in                      |
| `components/ui/`     | shadcn primitives and shared UI pieces                        |
| `components/layout/` | Identity gate, sidebar, top bar and page frame                |
| `features/`          | One module per page: sessions, plans, config pages, settings  |
| `hooks/`             | Shared React hooks                                            |
| `lib/`               | Auth, API client, identity and the event and handoff parsers  |
| `types/`             | The recorded event model                                      |
| `fixtures/`          | Recorded runs the tests read                                  |
