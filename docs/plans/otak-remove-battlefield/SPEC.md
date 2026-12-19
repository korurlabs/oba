# Spec: Remove the Otak Battlefield

## 1. Summary

Feature `otak-remove-battlefield`. Roles: every Otak member (web app). The Battlefield (one page with every lead and customer grouped by stage, drag to move a lead) is removed from backend and frontend as bloat. Success: no code, route, translation or test refers to the Battlefield; `/` lands on `/relations`, and `/battlefield` and `/board` answer 404; compile, unit tests, typecheck, lint and frontend tests pass.

In scope: the `GET /otak/battlefield` endpoint and its package, the relation-domain code only it uses, the frontend page, components, hooks, lib, API function, query keys, schema constants, translations, the nav item, the old `/board` entries in `next.config.mjs` (nothing replaces them), comments that name the Battlefield. Out of scope (user decision): `Relation.stage`, `PipelineStage`, `PATCH /otak/relations/{relationId}/stage` and all stage data stay; no schema change, no migration. The oba CLI does not call `/otak/battlefield` (checked: `git grep -i battlefield cli` is empty) and keeps using the stage endpoint.

## 2. User stories and acceptance criteria

```text
As an Otak member, I want the app without the Battlefield, so that I work from the relations list.
- [ ] The menu has no Battlefield item; Relations is the first item.
- [ ] Signing in without a callbackUrl lands on /relations; the tab title is the relations title.
- [ ] /battlefield, /board and /{en|nl|tr}/battlefield, /{en|nl|tr}/board are not redirected and answer 404.
- [ ] GET /otak/battlefield answers 404 (no handler), for every role.
- [ ] Relation lists, detail, stage badge and the stage filter work as before.
- [ ] PATCH /otak/relations/{id}/stage still works (CLI `oba otak relation update` with "stage").
```

## 3. Code references

All rows are existing and are deleted or edited; nothing new is added.

| Item | Action | Where |
|---|---|---|
| Package `apps/otak/battlefield` (controller, query service and impl, 3 constant classes) | delete | `backend/src/main/java/com/korur/oba/apps/otak/battlefield/**`, endpoint `BattlefieldController.java:42` |
| `BattlefieldControllerUnitTest`, `BattlefieldQueryServiceImplUnitTest` | delete | `backend/src/test/java/com/korur/oba/apps/otak/battlefield/**` |
| `RelationQueryService#listPipeline` | delete | `relation/service/RelationQueryService.java:35-41` |
| `RelationQueryServiceImpl#listPipeline`, its Javadoc and `BY_NAME` | delete | `relation/service/impl/RelationQueryServiceImpl.java:89-90,155-187` |
| Class Javadoc naming `pipelineOf`, `BattlefieldQueryServiceImpl`, `listPipeline` | edit | `RelationQueryServiceImpl.java:62,76-77,339` |
| `RelationSpecification#pipelineOf` | delete | `relation/specification/RelationSpecification.java:164-175` |
| `LISTING_PIPELINE` | delete | `relation/constant/service/RelationServiceLogConstant.java:21` |
| Javadoc naming battlefield or `listPipeline` | edit | `RelationListResponse.java:18-26`, `RelationMapper.java:97-98`, `RelationRepository.java:47,69-71`, `Relation.java:129`, `PipelineStage.java:13`, `RelationController.java:282` |
| `listPipeline_*` tests (3) | delete | `relation/service/impl/RelationQueryServiceImplUnitTest.java:299-318,334-362` |
| `listsAndBattlefieldWithHeaderOfAnotherOrganization_...`, `BATTLEFIELD_PATH` | edit | `relation/integration/RelationOrganizationIsolationIT.java:39,128-154` |
| `listFilter_customersByStage_andPipelineHoldLeadsAndCustomersOnly` | edit | `relation/integration/RelationMigrationIT.java:132-159` |
| Battlefield page | delete | `frontend/apps/otak/app/[locale]/(dashboard)/battlefield/page.tsx` |
| Components `battlefield-action-list`, `battlefield-drawer`, `battlefield-stage-tile` (+test), `battlefield-toolbar`, `relation-battlefield-card`, `relation-battlefield-view` (+test) | delete | `frontend/apps/otak/features/relations/components/` |
| `use-battlefield-params.ts`, `lib/battlefield.ts` (+test), `lib/battlefield-overview.ts` (+test) | delete | `features/relations/hooks/`, `features/relations/lib/` |
| `HOME_PATH`, metadata title, gateway doc | edit | `app/[locale]/page.tsx:16,32,81` |
| `/board` entries | delete | `next.config.mjs:10-16` |
| Nav item, `Kanban` import, `fill`, comment | edit | `components/layout/app-shell.tsx:9,61,71,109-112` |
| `getRelationBattlefield`, `changeRelationStage`, imports `RelationListItem`, `RelationStageRequest`, `PipelineStage` | delete | `features/relations/api/index.ts:5,10,13,69-76,89-97` |
| `API_ROUTES.relations.battlefield`, `.stage` | delete | `lib/api-routes.ts:5,8` |
| `RELATION_KEYS.battlefield`, `.stageChanges` | delete | `features/relations/hooks/query-keys.ts:16-18,28-33` |
| `useRelationBattlefield`, `StageChange`, `useChangeRelationStage`, battlefield key in `invalidateRelationQueries` | delete | `features/relations/hooks/use-relations.ts:15,20,26,108,118,190-259,263` |
| `prefetchRelationBattlefield` | delete | `features/relations/lib/prefetch.ts:6,47-59` |
| `relationStageRequestSchema`, `RelationStageRequest`, `BATTLEFIELD_MAX_LEADS`, comment on `OPEN_LEAD_STAGES` | delete / edit | `features/relations/schemas/index.ts:81,111-112,174-178,336` |
| Comment naming the battlefield's `?type=` link | edit | `features/relations/components/relation-create-view.tsx:15` |
| `sidebar.battlefield`, `relations.battlefield` block, `relations.toast.moveError` | delete | `locales/{en,nl,tr}.json:7,210,226-268` |

Kept, verified to have other callers: `useOutreaches` (outreaches views), `memberName` (`relations/lib/owner-options.ts`), `RelationStageBadge` (detail view), `LEAD_STAGES`/`CUSTOMER_STAGES` (`relation-filters.ts`), `@dnd-kit/core` (documents), `RelationSpecification#filterBy`, `RelationRepository#findMainContacts` (used by `list`), the `OTK_STA_*` entries of `lib/relation-error.ts` (generic server error map), the `fill` prop of `@oba/ui/sky/app-shell` (shared package).

## 4. Technical design

### 4.1 Domain

Otak relation domain (`apps/otak/relation`) on the backend, `features/relations` in `frontend/apps/otak`. The Battlefield package owned no data; it read through `RelationQueryService#listPipeline`. Removing it leaves `listPipeline` and `pipelineOf` without a production caller, so both go.

### 4.2 Data model

Not applicable. `Relation.stage` and `PipelineStage` stay unchanged; only their Javadoc stops naming the Battlefield (`Relation.java:129` "Stage on the battlefield" becomes "Stage in the sales pipeline"; `PipelineStage.java:13` likewise).

### 4.3 Migrations

Not applicable.

### 4.4 API contract

Removed: `GET /otak/battlefield` (MEMBER, `List<RelationListResponse>`). After removal no handler matches and the API answers its standard 404. Unchanged: every `/otak/relations/**` endpoint. `RelationController.java:282` description: "Moves a lead to another stage of the battlefield." becomes "Moves a lead to another stage of the pipeline."

### 4.5 Service layer

Delete `List<RelationListResponse> listPipeline(UUID organizationId)` from the interface and impl, `BY_NAME`, `LISTING_PIPELINE` and `RelationSpecification.pipelineOf(UUID)`. Rewrite the comments that name them so they name only `list`: `RelationQueryServiceImpl` class Javadoc (scoping through `filterBy` or `ensureRelationExists`; drop the Battlefield caller), `mainContacts` Javadoc ("Called by {@link #list}"), `RelationRepository#findMainContacts` ("one page", caller `list` only), `RelationMapper#toListResponse` ("Called by ...#list"), `RelationListResponse` ("One row of the Leads, Customers and Suppliers lists", built in `list`, answered by `RelationController#listRelations`). Remove imports that become unused (`Sort` stays only if still referenced; compile and IDE check decide). No transaction or error-handling change.

### 4.6 Client

- Routes: delete `(dashboard)/battlefield`. `app/[locale]/page.tsx`: `HOME_PATH = "/relations"`; `generateMetadata` reads `getTranslations("relations")` and `t("title")`; doc line "active -> the relations list".
- `next.config.mjs`: delete the `/board` and `/:locale(en|nl|tr)/board` entries and add none for `/battlefield`, so the old paths are not redirected and answer 404.
- `app-shell.tsx`: drop the Battlefield item and the `Kanban` import, drop the `fill` prop and its comment, and fix the comment at line 61 ("Otak owns only its own screens").
- Data layer: after the deletions in section 3, `invalidateRelationQueries` invalidates `lists` (and `detail` when given); its doc drops "and the battlefield". `useChangeRelationType` doc (line 263) drops "and the battlefield". `OPEN_LEAD_STAGES` doc: "The stages a lead is worked in."
- Translations: in each of en, nl, tr remove `sidebar.battlefield`, the `relations.battlefield` object and `relations.toast.moveError` (remove the trailing comma left on `typeChangeError`). Keys stay in the same order in the three files.

## 5. Access control

Not applicable: no operation is added or changed. The removed endpoint needed MEMBER; nothing replaces it.

## 6. Integration points

oba CLI: unaffected; it uses `PATCH /otak/relations/{id}/stage` and the relations list, never `/otak/battlefield`. Mobile and other web apps: no reference (`git grep -il battlefield` lists only the files in section 3 and the historical `docs/plans/otak-outreach-purpose/SPEC.md`, which is left as is).

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | coding-engineer | frontend (otak) | Delete Battlefield page, components, hooks, lib and tests; edit home page, `next.config.mjs`, shell, API, routes, query keys, hooks, prefetch, schemas, create view comment, locales | `frontend/apps/otak/**` per section 3 | none | ~300 | 1 |
| 2 | coding-engineer | backend | Delete `battlefield` package and its tests; delete `listPipeline`, `BY_NAME`, `pipelineOf`, `LISTING_PIPELINE`; edit Javadoc and Swagger text; edit the unit test and both ITs per section 8 | `backend/src/**/otak/battlefield/**`, `backend/src/**/otak/relation/**` | none (merges with 1) | ~160 | 1 |

Deleted files count 0 (skill `pr-size-limit`), so only the edits count: about 460, one pull request. Run unit 1 before unit 2 so that the page never calls a removed endpoint. If the measure command in `pr-size-limit` gives more than 600 before the push, split: PR 1 = unit 1, PR 2 = unit 2, merged in that order.

## 8. Testing

Test changes (backend):
- `RelationQueryServiceImplUnitTest`: delete the three `listPipeline_*` tests; the `list_*` tests keep the main-contact and person/business mapping covered.
- `RelationOrganizationIsolationIT`: drop `BATTLEFIELD_PATH` from the loop; replace `ownBattlefield` with a tenant A call to `RELATIONS_PATH` without `type` (every type) that contains `relationId` and `customerOfAId` and not `relationOfBId`; rename the test to `listsWithHeaderOfAnotherOrganization_showNothingOfTheRelationOfA`.
- `RelationMigrationIT.listFilter_customersByStage_...`: drop the three `pipelineOf` lines and rename to `listFilter_customersByStage_holdCustomersOnly`; keep the PARKED lead and the supplier rows (they prove the customer filter leaves them out) and drop the variable names that become unused. `saveRelation_supplierWithStage_isRejected` keeps the "supplier has no stage" rule covered.

Verification commands:
- `cd backend && ./mvnw -q -DskipTests compile test-compile` then `./mvnw test` (unit tests, nothing running). ITs (`./mvnw verify` under `kagi run`, stack up) run in CI or by the user.
- `cd frontend/apps/otak && bun run typecheck`, `npx eslint .`, `bun run test` (the otak tests use `bun:test`, not vitest).
- `git grep -n -i battlefield -- backend frontend cli` returns nothing; `git grep -n -E 'listPipeline|pipelineOf|stageChanges|changeRelationStage|BATTLEFIELD_MAX_LEADS'` returns nothing.
- Size: the measure command of skill `pr-size-limit` gives 600 or less.

Manual (any member): sign in without a deep link and land on `/relations`; open `/battlefield`, `/board`, `/nl/battlefield` and get the 404 page; the menu shows no Battlefield; a relation detail still shows its stage badge; `oba otak relation update <id>` with `{"stage":"WARM"}` still moves a lead.

## 9. Non-functional requirements

Not applicable beyond the above. One fewer full-pipeline query per home visit.

## 10. Open questions and risks

Assumptions to confirm:
1. Stage changes in the web app. The Battlefield drag was the only web UI that changes a lead's stage; the edit form does not send `stage`. Taken: remove the frontend stage-change hook and API function with the Battlefield, so a stage changes only through the CLI (`oba otak relation update`) or a type change. Alternative: keep `changeRelationStage` and a simplified `useChangeRelationStage`, and add a stage select on the relation detail page in a follow-up; that adds a small feature (about 80 lines) and keeps `moveError`.
2. Superseded on 2026-12-19: the old paths answer 404 (see Revisions).

Risks: bookmarks to `/battlefield` or `/board` now answer 404, as do browsers that cached the old 308 from `/board` to `/battlefield`.

## Revisions

2026-12-19: the old paths answer 404, and only `/` lands on `/relations`. After the first merge the user dropped the `/battlefield` and `/board` redirects, because compatibility redirects for a removed page are bloat. Superseded text:
- Section 1: "`/`, `/battlefield` and `/board` land on `/relations`"; in scope: "the redirects".
- Section 2: "/battlefield, /board and /{en|nl|tr}/battlefield, /{en|nl|tr}/board redirect (308) to /relations, keeping the locale prefix."
- Section 3: "`/board` redirects | edit | `next.config.mjs:10-16`".
- Section 4.6: "`next.config.mjs` redirects, all `permanent: true` (308, as today): `/board` and `/battlefield` to `/relations`; `/:locale(en|nl|tr)/board` and `/:locale(en|nl|tr)/battlefield` to `/:locale/relations`. Comment: the Battlefield and the older `/board` were removed; bookmarks land on the relations list; keep the existing locale note."
- Section 7: "edit home page, redirects, shell".
- Section 8: "open `/battlefield`, `/board`, `/nl/battlefield` and land on `/relations` in that locale".
- Section 10: "2. Redirects stay permanent (308), as the current `/board` redirect is. Alternative: temporary (307), which browsers do not cache, if `/battlefield` might come back." and "Risks: browsers that cached the old 308 `/board` to `/battlefield` take one extra hop, which the new `/battlefield` redirect covers."
