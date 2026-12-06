# Contributing to Oba

Thank you for helping. Open an issue first for anything larger than a small fix, so we can agree on the approach before you write it.

## Pull requests

- Branch from `main` and keep one change per pull request.
- Run the checks of the parts you changed before you push; they are the same ones CI runs (see the README, "Checks"):
  - backend: `mvn clean verify` in `backend`, with the services of `backend/docker-compose.ci.yaml` running;
  - frontend: `bun install --frozen-lockfile`, `bun run build`, `bun turbo run typecheck` and `bun turbo run test` in `frontend`;
  - a CLI: `make build`, `go vet ./...`, `make test` and `make lint` in its directory.
- A database change is a new Flyway migration in `backend/src/main/resources/db/migration`; never edit a migration that is already on `main`.
- Never commit a secret or an `.env` file. Only `.env.example` files with placeholder values belong in the repository.
- Pull requests from forks run CI with a read-only token and no secrets, and a maintainer approves the first run.

## Java code style

The backend writes every method as plain steps that a junior reads at once, in main and in test code:

- No Stream API (`stream()`, `Collectors`, `IntStream` and the like): write a `for` loop that fills a collection declared above it, of the same type the collector made.
- No ternary operator `?:`: write `if`/`else` assigning a local declared above it. `switch` is fine.
- No Map helper that takes a function (`computeIfAbsent`, `computeIfPresent`, `compute`, `merge`): write `get`, a null check and `put`. No `Optional` `map`, `filter`, `ifPresent` or `orElseGet` chain, and no `forEach`, `removeIf` or `replaceAll` with a lambda: use `orElse(null)` with an `if`, or a loop. `orElseThrow` stays.
- A public service method reads as named business steps with a `//` comment above each; its loops and branches live in short private helpers named for the business question they answer. Tests have one `@Nested` class per public method and one test per business rule, with a `@DisplayName` sentence.
- `ExplicitJavaUnitTest` (in `backend/src/test/java/com/korur/oba/dojo/architecture`) fails the build on any of these constructs, with the file and line. Its only exception is a short, named list of atomic `compute` calls on a `ConcurrentHashMap`, kept because their per-key atomicity guards rate limits and sessions; that list may only shrink.
- Until the existing code is rewritten, the packages and classes listed in `backend/src/test/resources/explicit-java/pending/` are skipped. Do not add a prefix there; a new package is checked from its first file.

## Licence

By contributing you agree that your contribution is licensed under the licence of the directory it changes: the GNU Affero General Public License v3.0 for the repository, and the MIT License for `cli/oba`.
