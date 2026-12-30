# Spec: connect a repository with a chosen pack list

## 1. Summary

Feature `skills-connect-repository-packs`. Role affected: the organization OWNER who connects a repository (CLI `oba skills repository add`, web connect dialog on the Repositories page).

Today a connect builds the first release from the organization's required packs only, and refuses with 409 SKL_CFG_038 when none of them (nor an ancestor) has an approved version. An organization with no required pack, such as this one (`oba skills pack required korur` fails with SKL_CFG_031 because child packs override korur items), cannot connect a repository without agent config, such as `korurlabs/kara`. After this change the connect request carries the repository's own pack list, the first release composes the required packs plus the chosen ones, and the approved check passes when any composed pack or an ancestor has an approved version. Success: `oba skills repository add git@github.com:korurlabs/kara.git --pack korur` connects kara with release 1.

In scope: the POST body, the service and validator, the CLI flag, the web picker, docs and tests. Out of scope: the `PUT /skills/repositories/{id}/packs` flow, the seed connect path (`RepositoryServiceImpl.connectRepository`), the `pack required` command, and folder mounts from the CLI.

## 2. User stories and acceptance criteria

```text
As an OWNER, I want to choose packs when I connect a repository, so that it gets a release even when no pack is required.
```

- [ ] `POST /skills/repositories` with `packs: [{packId, rootPath: null}]` stores those rows (position in request order) and answers 201 with release 1 composed of the required packs plus the chosen ones.
- [ ] With no required pack and a chosen pack whose chain has an approved version, the connect succeeds.
- [ ] `packs` left out, null or empty behaves exactly as today (required packs only); SKL_CFG_038 then keeps its 409.
- [ ] Chosen packs and required packs that all lack an approved version anywhere on their chains: 409 SKL_CFG_038, nothing written.
- [ ] A pack id the organization does not have, or a deleted pack: 404 SKL_NF_001 with `packId`, nothing written. A pack listed twice: 422 SKL_CFG_001 (PACK_DUPLICATE). A bad folder: 422 SKL_CFG_026. A composition that breaks a rule: 422 SKL_CFG_001 or 409 SKL_CFG_003. Every refusal rolls the repository back.
- [ ] A chosen pack that is also required is accepted and composed once (the composer already does this).
- [ ] Only OWNER may connect (unchanged); a MEMBER or ADMIN gets 403 GEN_SEC_003.

```text
As an OWNER using the CLI, I want `oba skills repository add <remote> --pack <name>` (repeatable), so that I can connect from a terminal.
```

- [ ] Each `--pack` is resolved against `GET /skills/packs` by id, then exact name, then name with case ignored; the packs are sent at the root in flag order.
- [ ] An unknown name fails with exit 2 and `pack "<name>" not found in this organization; its packs are: ...`, before the POST. A name matching several packs case-insensitively is refused with their ids. The same pack given twice is refused locally. No `--pack`: no pack list read, body as today.
- [ ] SKL_CFG_038 text names `--pack`: see 4.6.

```text
As an OWNER on the web, I want to pick packs in the connect dialog, so that the first release has them.
```

- [ ] The dialog lists the required packs read only and lets the owner add pack rows (pack and optional folder), as the packs dialog does.
- [ ] Rows are checked as in the packs dialog before the POST; a server refusal naming a row marks it.
- [ ] Connect is disabled while the pack list loads; a failed load shows the error with a retry.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `POST /skills/repositories`, OWNER | existing | `backend/src/main/java/com/korur/oba/apps/skills/repository/controller/RepositoryController.java:98` |
| `RepositoryCreateRequest` | existing | `.../repository/dto/request/RepositoryCreateRequest.java:17` |
| `RepositoryPackItemRequest` (packId, rootPath) | existing | `.../release/dto/request/RepositoryPackItemRequest.java:21` |
| `ReleaseConstant.PACKS_MAX = 50` | existing | `.../release/constant/ReleaseConstant.java:33` |
| `RepositoryPackService.createRepository` | existing | `.../release/service/RepositoryPackService.java:148` |
| `RepositoryPackServiceImpl.createRepository`, `lockTheRequiredPacks` | existing | `.../release/service/impl/RepositoryPackServiceImpl.java:299`, `:324` |
| `writeRows`, `requireValidFolders`, `resolvePacks`, `causeOf` | existing | same file `:346`, `:368`, `:416`, `:445` |
| `Composer.compose(org, repo, mounts, replaced)` | existing | `.../release/helper/Composer.java:136` |
| `ReleaseValidator.ensureAnyRequiredPackApproved` | existing | `.../release/validator/ReleaseValidator.java:48` |
| `RELEASE_NOTHING_APPROVED` (SKL_CFG_038) | existing | `.../core/exception/enums/ExceptionDomainSkillsError.java:69` |
| `REPOSITORY_CREATE_NOTHING_APPROVED` | existing | `.../release/constant/ReleaseExceptionLogConstant.java:21` |
| `RepositoryCreateResponse.release` description | existing | `.../release/dto/response/RepositoryCreateResponse.java:22` |
| CLI `addOptions`, `addCmd`, `--name` flag | existing | `cli/oba/cmd/apps/skills/repository/repository.go:9`, `:29`, `:49` |
| CLI `runAdd` | existing | `cli/oba/cmd/apps/skills/repository/add.go:19` |
| CLI `explainRefusal` SKL_CFG_038 case | existing | `cli/oba/cmd/apps/skills/repository/refusal.go:27` |
| CLI `repositoryCreateRequest`, `CreateRepository` | existing | `cli/oba/internal/apps/skills/client/repositories.go:42`, `:50` |
| CLI `Client.Packs`, `Pack` | existing | `cli/oba/internal/apps/skills/client/packs.go:42`, `:15` |
| CLI `packNamed` (model for the resolver) | existing | `cli/oba/cmd/apps/skills/pack/pack.go:89` |
| CLI pack resolver `packsNamed` | new | `cli/oba/cmd/apps/skills/repository/packs.go`, modelled on `pack.go:89` |
| Web `ConnectRepositoryDialog` | existing | `frontend/apps/skills/features/repositories/components/connect-repository-dialog.tsx:45` |
| Web `PackRowFields`, `PacksForm` rows list | existing | `.../components/repository-packs-dialog.tsx:64`, `:168-197` |
| Web `packOptions`, `checkRows`, `refusedRowKey` | existing | `.../components/repository-pack-rows.ts:58`, `:82`, `:137` |
| Web `PackRowsEditor` | new | `.../components/pack-rows-editor.tsx`, extracted from `repository-packs-dialog.tsx:64-197` |
| Web `repositoryCreateRequestSchema` | existing | `.../repositories/schemas/index.ts:15` |
| Web `repositoryPackItemRequestSchema`, `PACK_LIMITS` | existing | `frontend/apps/skills/features/scope/schemas/index.ts:93`, `:26` |
| Web `useRepositoryPackChoice`, `useCreateRepository` | existing | `.../repositories/hooks/use-repository-packs.ts:17`, `.../hooks/use-repositories.ts:29` |
| Web `usePackList` | new | in `use-repository-packs.ts`, modelled on its `packs` query (`:20-24`) |
| CLI docs | existing | `cli/oba/README.md:633-639` |

## 4. Technical design

### 4.1 Domain

Skills, `release` package (connect lives in `RepositoryPackServiceImpl` since PR #201). `pack` (PackQueryService) and `repository` (RepositoryService) are reached through their services, as today.

### 4.2 Data model

No entity change. The chosen packs become `RepositoryPack` rows (repositoryId, packId, rootPath, position) through `writeRows`, exactly as `PUT .../packs` writes them.

### 4.3 Migrations

Not applicable.

### 4.4 API contract

`POST /skills/repositories`, OWNER, header `X-Organization-ID`. One new optional field:

```java
@Schema(description = "The repository's own packs in display order, 0 to 50, each at the root or in a folder; "
        + "null or empty composes the required packs only", nullable = true)
@Size(max = ReleaseConstant.PACKS_MAX)
List<@NotNull @Valid RepositoryPackItemRequest> packs
```

Response unchanged (`RepositoryCreateResponse`); the `release` description becomes "composed of the organization's required packs and the chosen ones". Errors: existing list plus 404 SKL_NF_001 with `packId`, 422 SKL_CFG_001 (PACK_DUPLICATE), 422 SKL_CFG_026 with `rootPath`. SKL_CFG_038 stays 409 with the new wording: "No pack the repository would compose, nor an ancestor of one, has an approved version, so the repository would get no release." Update `@Operation`/`@ApiResponses` text at `RepositoryController.java:95-115` and the Javadoc at `RepositoryPackService.java:128-147`.

### 4.5 Service layer

`createRepository(User, UUID, RepositoryCreateRequest)` keeps its signature and `@Transactional`. Steps, each a named private helper per `java-explicit-code` (loops, no streams or ternaries in new code):

1. `mountsOf(request)`: the items as `PackMountInternal` in order; null gives an empty list.
2. Composed packs: `TreeSet` of the required pack ids plus every mount pack id. `lockTheRequiredPacks` becomes `lockThePacks(Set<UUID>)`; locks in id order, the order an approval and a pack list change take.
3. `resolvePacks(organizationId, mountPackIds)`: 404 and duplicate refusals, before the approved check so an unknown id never reads as SKL_CFG_038.
4. `releaseValidator.ensureAnyPackApproved(actor, organizationId, composedPacks)`: the renamed check, same logic over the given set.
5. `repositoryService.createRepository`, then `releaseService.lockReleases(id)`.
6. `requireValidFolders(organizationId, id, mounts)`, then `writeRows(id, mounts)` when the list is not empty.
7. `composer.compose(organizationId, id, mounts, Map.of())`, `requireValid`, `releaseTheFirstVersion`, as today.

Rename the log constant text to "no composed pack or its ancestors has an approved version". Update the class Javadoc (`RepositoryPackServiceImpl.java:71-78`) and the `ReleaseValidator` Javadoc.

### 4.6 Client

CLI: `addOptions` gains `packs []string`; `addCmd.Flags().StringArrayVar(&addOpts.packs, "pack", nil, "a pack the repository composes at its root, by name or id; repeat for more")`. `Use` becomes `add [<remote>] [--name <name>] [--pack <name>]...`; `Long` explains the chosen packs. In `runAdd`, when `--pack` is given, `api.Packs` once, then `packsNamed(packs, args)` (new `packs.go`): trim, refuse empty, match id (`userinput.IsID`, `strings.EqualFold`), exact name, case-ignored name; 0 matches is `&client.APIError{Status: http.StatusNotFound, ...}`; several are refused with their ids; a pack given twice is refused. `CreateRepository(ctx, remoteURL, name string, packIDs []string)`; body gains `Packs []repositoryPackItem `json:"packs,omitempty"`` with `PackID string `json:"packId"``. New SKL_CFG_038 text: "not connected: no pack the repository would compose has an approved version, so it would get no release; approve a version of a pack and pass it with --pack, or mark a pack required". README `:633-639`: an example with `--pack korur` and one sentence.

Web: extract the rows list, `PackRowFields` and the Add pack button into `PackRowsEditor({ packs, rows, invalidRowKey, disabled, onChange })`; `PacksForm` uses it unchanged in behavior. `usePackList(enabled)` returns the `VERSIONED_KEYS.packs` query; `useRepositoryPackChoice` uses it. `ConnectRepositoryDialog` adds a "Packs" section under Name: required pack names read only ("Every repository receives: ..." or "No pack is required."), then `PackRowsEditor`. Submit runs `checkRows(rows)`, then `repositoryCreateRequestSchema` with `packs: checked.data.packs`; a refusal sets the message and `refusedRowKey`. Schema: `packs: z.array(repositoryPackItemRequestSchema).max(PACK_LIMITS.repositoryPacksMax, ...).optional()`, sent only when non-empty. `useCreateRepository` additionally invalidates `VERSIONED_KEYS.packs(org)`, since a chosen folder changes a pack's mount paths. Description text: "Skills delivers the organization's required packs and the packs you choose." `NOTHING_APPROVED_TEXT`: "No pack the repository would receive has an approved version yet, so it would get no release. Choose a pack with an approved version, or approve a version first."

## 5. Access control

Connect stays OWNER (`@RequiredUserAccess(OrganizationMemberRole.OWNER)`, `RepositoryController.java:99`). Reading packs for the picker is `GET /skills/packs`, MEMBER (unchanged). The web button is already owner-only on the Repositories page. Tenant separation: `resolvePacks` and the composer read packs only through `organizationId`, so another organization's pack id answers 404.

## 6. Integration points

Composer, release signing and validation are reused unchanged. Approvals lock packs before reading the repositories that compose them; the connect now locks the chosen packs too, so an approval sees the new repository before or after, never half. Seed connects (`connectRepository`) are untouched.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit |
|---|---|---|---|---|---|
| 1 | coding-engineer | backend | `packs` field, validator rename and text, service steps, error and log text, Swagger and Javadoc | `RepositoryCreateRequest`, `ReleaseValidator`, `RepositoryPackServiceImpl`, `RepositoryPackService`, `RepositoryController`, `RepositoryCreateResponse`, `ExceptionDomainSkillsError`, `ReleaseExceptionLogConstant` | none |
| 2 | full-stack-test-engineer | backend | unit and IT cases of section 8 | `ReleaseValidatorUnitTest`, `RepositoryPackServiceImplUnitTest`, `RepositoryCreateIT` | 1 |
| 3 | coding-engineer | CLI | `--pack`, resolver, client body, refusal text, README | `repository.go`, `add.go`, `packs.go` (new), `refusal.go`, `client/repositories.go`, `README.md` | 1 |
| 4 | coding-engineer | frontend | `PackRowsEditor` extraction, `usePackList`, schema, dialog | `pack-rows-editor.tsx` (new), `repository-packs-dialog.tsx`, `connect-repository-dialog.tsx`, `schemas/index.ts`, `use-repository-packs.ts` | 1 |
| 5 | full-stack-test-engineer | CLI, frontend | tests of section 8 | `add_test.go`, `client/repositories_test.go`, `connect-repository-dialog.test.tsx`, `create-schemas.test.ts` | 3, 4 |

Units 3 and 4 can run in parallel.

## 8. Testing

Backend unit: validator passes on an approved chosen pack with no required pack, on an approved ancestor of a chosen pack, refuses when none is approved. Service: locks required plus chosen packs in id order before `createRepository`; unknown pack is 404 with no repository created; duplicate is refused; rows written in order; compose called with the mounts; empty `packs` keeps today's calls.
Backend IT (`RepositoryCreateIT`, Postgres): no required pack, approved `korur` chosen: 201, release 1, one `repository_pack` row; chosen pack unapproved: 409 SKL_CFG_038, no repository; another organization's pack id: 404, nothing written; 51 packs: 422 GEN_VAL_001; existing cases still pass.
CLI: body carries `packs` in flag order; id, exact and case-ignored matching; unknown name exits 2 and sends no POST; ambiguous name lists ids; repeated pack refused; no `--pack` makes no `GET /skills/packs`; new SKL_CFG_038 text.
Web: schema accepts and caps `packs`; dialog sends chosen rows, marks a refused row, disables Connect while packs load, shows the new SKL_CFG_038 text; packs dialog tests still pass.
Manual: as OWNER, connect `korurlabs/kara` with `--pack korur`, then `oba skills sync` in its checkout; the same in the web dialog on a scratch remote; as MEMBER, the CLI prints the OWNER refusal.

## 9. Non-functional requirements

Security: pack ids are validated by type and resolved in the organization only; the remote is still never echoed. The picker uses labelled native selects and inputs, as the packs dialog. No performance concern: at most 50 packs.

## 10. Open questions and risks

Assumptions to confirm:

1. Body shape: `packs` reuses `RepositoryPackItemRequest` (packId and folder), the shape of `PUT .../packs`. Alternative: a plain `packIds` list at the root only; simpler, but the web picker could not mount in a folder and the two endpoints would differ.
2. Placement: the field goes on the repository-domain `RepositoryCreateRequest`, importing a release DTO (the controller already imports `release`). Alternative: a new release-domain connect request; cleaner layering, but the controller and `RepositoryService.createRepository` signatures change.
3. CLI `--pack` composes at the root only; folders are set later with the packs dialog. Alternative `--pack name=folder` adds parsing and folder errors to the CLI.
4. The CLI resolver lives in the repository command (`packs.go`) and follows the exact-match convention; `pack required`'s `packNamed` stays as is. Alternative: one shared resolver in `client/packs.go` used by both, which changes `pack required`'s error text and exit code.
5. SKL_CFG_038 keeps its code and status and only its message changes; clients match on the code.
6. The web dialog disables Connect while the pack list loads or has failed. Alternative: allow a connect with required packs only, at the risk of connecting without the intended packs.

Risk: the lock set of a connect grows with the chosen packs; ordering stays by id, so no new deadlock.

## Revisions

None.
