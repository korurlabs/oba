# Oba

[![Artifact Hub](https://img.shields.io/endpoint?url=https://artifacthub.io/badge/repository/korur)](https://artifacthub.io/packages/search?repo=korur)

Oba is an agentic operations platform for companies whose products and services cannot afford to go down. Agents run the operations work around the clock: they triage incidents, find the vulnerabilities that affect the organization's own systems, rate their impact and open the pull request that patches them, keep the security score current with every check, and track every backup that ran or failed. People steer, review and take over where judgment is needed, and the features and bugs the teams ship run on the same boards.

Every step an agent takes is traceable. Each action is logged with the agent, the time, what it read and what it changed, so an organization can always answer who did what, why and with what result, whether the actor was a person or an agent.

Agents and people work side by side on one leaderboard, because Oba is built for performance-driven teams in intense, mission-critical environments. Oba is not a general business platform: every app in it exists to run, prove or support mission-critical operations.

## Apps

Oba is one API and one web workspace. Its apps share the same sign-in, organizations and members, and each one answers one question.

| App | Question it answers | Available today | In progress or planned |
|---|---|---|---|
| Kazan | What is happening in production, and what are we doing about it? | Tickets of type bug, feature, improvement, tech debt, problem and incident; boards, sprints, backlog, milestones and a roadmap; incidents opened from Alertmanager through alert routes; a leaderboard of resolved work on the home page; the compliance score, a rating computed from the organization's weighted security controls, with a breakdown by category and a trend; daily updates and a pull request channel | In progress: backup runs from Azure connections, then an assessment against the 3-2-1-1-0 rule. Planned: vulnerability records (KVE) with the organization's own impact score, linked to a CVE when one exists and also raised by its own scans, patched by an agent that opens a pull request; disaster recovery drills; chaos engineering; support tickets with SLA clocks |
| Otak | Who do we work with, and can we trace every step from first contact to the end of the agreement? | Relations (leads, customers, suppliers) and their contacts; ideal customer profiles; outreach; campaigns on LinkedIn, X and newsletter; events; mail templates and mail senders | Planned: contracts with their SLA terms, which Kazan's SLA clocks read |
| Drive | Where are our files, and who may open them? | Documents in folders, edited in the browser, and document templates | |
| Chat | Who do we talk to, and where? | Channels, direct messages, threads and voice calls | In progress: spaces and space groups |
| Kalkan | What should be true, and can we prove it? | Technical documentation: pages that people and agents read and write from the browser or the terminal, with per-section access and history | Planned: the compliance database (policies, controls, risks, evidence) and a compliance score computed from Kazan's records |
| Skills | How do our AI agents work, and what did they do? | The agents log: the rules, skills, conventions, guardrails and lessons delivered to AI coding agent sessions as signed releases, and the sessions recorded back. Skills also runs agent work on tickets: the plans, the runs and their pull requests | |
| Ulak | Who belongs to the organization, and what may they do? | Organization administration: people, agents, groups, access, invitations and legal entities | Planned: the organization's integrations |
| Account | Who am I in Oba? | A user's profile, organizations, invitations and onboarding | |

Kazan is where the work happens and Kalkan is where the standard is kept. A definition or target belongs in Kalkan and changes through review; a live state or an action belongs in Kazan and changes by the minute, often without a person. Otak owns the customer and the agreement, and Kazan owns the work done for them.

Oba is not a monitoring tool. It stores no metrics or logs and evaluates no alert rules. It takes signals from the monitoring and security tools an organization already runs, and answers what a signal means, who is on it and how its handling is proven. A status that stops arriving is shown as unknown, never as the last green value.

The `oba` CLI reaches every app from the terminal (`oba kazan`, `oba otak`, `oba kalkan`, `oba skills`, `oba ulak`, `oba drive`, `oba chat`), so agents work through the same API as people. `kazan-mobile` is the Kazan app for phones.

## Architecture

The backend is Spring Boot 4.2 on Java 25 with Maven, PostgreSQL 16 with Flyway migrations, Keycloak for sign-in and Azure Blob Storage (Azurite locally) for files. The frontend is a Bun and Turborepo workspace of Next.js 16 apps with React 19 and Tailwind CSS v4, sharing the packages `@oba/ui` and `@oba/shared`; `kazan-mobile` is an Expo app. The CLI is a Go 1.26 module.

```
backend/             the Oba API (package com.korur.oba): apps under apps.<app>; platform packages dojo, shrine, connect
frontend/
  apps/              kazan, otak, drive, chat, kalkan, skills, ulak, account, mail, kazan-mobile
  packages/          ui, shared
  tooling/           eslint, prettier and typescript configs
cli/oba/             the oba CLI
scripts/             local start and stop scripts
devstack.yaml        the local stack for devstack
```

All data belongs to an organization, and integrations are per organization and authenticated by a token, so any organization can self-host Oba and connect it to its own cloud. A Helm chart is published at `oci://ghcr.io/korurlabs/charts/oba`.

## Run locally

You need Java 25, Maven, Bun 1.3, Node.js 22, Go 1.26 for the CLI, and Docker or Podman with Compose.

Start PostgreSQL (`127.0.0.1:5438`), Keycloak (`http://localhost:8086`, realm `sensey` imported from `backend/src/main/resources/podman/keycloak/realm/`) and Azurite (`127.0.0.1:10000`):

```sh
cd backend
docker compose up -d
```

Start the API on `http://localhost:8080`; Flyway migrates the database on start:

```sh
cd backend
export ENCRYPTION_SECRET="$(openssl rand -hex 32)"
export AZURE_STORAGE_BLOB_BASE_URL=http://127.0.0.1:10000/devstoreaccount1
export SPRING_PROFILES_ACTIVE=local,test
mvn spring-boot:run
```

The API refuses to start without `ENCRYPTION_SECRET` and `AZURE_STORAGE_BLOB_BASE_URL`. Keep the same `ENCRYPTION_SECRET` between restarts, or data encrypted earlier cannot be read. The `test` profile signs Skills releases with a key generated on each start; set `CONFIG_SIGNING_KEY` and `CONFIG_SIGNING_KEY_ID` and drop that profile to keep one key. Every other default is in `backend/src/main/resources/application.properties` and can be overridden with an environment variable.

Start a web app:

```sh
cd frontend
bun install
cd apps/kazan
bun run dev
```

Each web app has a fixed dev port: `kazan` 3002, `skills` 3014, `ulak` 3016, `account` 3017, `otak` 3018, `kalkan` 3019, `drive` 3020, `chat` 3021, `mail` 3022. An app reads `API_BASE_URL` (`http://localhost:8080`), `AUTH_URL` and `BASE_URL` (its own URL), `AUTH_SECRET`, `AUTH_KEYCLOAK_ISSUER` (`http://localhost:8086/realms/sensey`), `AUTH_KEYCLOAK_ID` (`oba`) and `AUTH_KEYCLOAK_SECRET` (the secret of the `oba` client in the imported realm) at run time. Kazan, Ulak, Account, Otak, Kalkan, Drive and Chat share one session cookie, so they need the same `AUTH_SECRET`. Mail has a session and a client of its own, because its token opens a mailbox: set `AUTH_KEYCLOAK_ID` to `oba-mail` with the secret of that client, and give it another `AUTH_SECRET`. Keycloak imports the realm only once, so a local database from before that client has to be reset, or the client added by hand. The URLs of the other apps go in `KAZAN_URL`, `SKILLS_URL`, `KALKAN_URL`, `OTAK_URL`, `DRIVE_URL`, `CHAT_URL`, `MAIL_URL`, `ULAK_URL` and `ACCOUNT_URL`.

Build and test the CLI with `make build` and `make test` in `cli/oba`.

[devstack](https://github.com/korurlabs/devstack) starts the whole stack from `devstack.yaml` with `devstack up`, on ports of its own so several checkouts can run side by side. Its app units read their secrets through Kagi, so without a Kagi account use the steps above.

## Checks

Every pull request and every push to `main` runs the workflows in `.github/workflows/` for the parts it changes: `backend-build-test.yml` (`mvn clean verify`, split into the unit tests and two parts of the integration tests against PostgreSQL and Azurite), `frontend-build-typecheck-test-lint.yml` (build, type check and tests of every workspace) and `cli-oba-build-vet-test-lint.yml` (`make build`, `go vet`, `make test` and golangci-lint).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

Oba is free software under the GNU Affero General Public License v3.0; see [LICENSE](LICENSE). The `oba` CLI in `cli/oba` is under the MIT License ([cli/oba/LICENSE](cli/oba/LICENSE)).
