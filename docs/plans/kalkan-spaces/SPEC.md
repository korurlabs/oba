# Spec: Kalkan spaces replace the hardcoded root sections

## 1. Summary

Feature `kalkan-spaces`. Roles: every Kalkan reader (sidebar, Overview, section route), organization OWNER and ADMIN (restructure), and the operator who runs the one-off move with the oba CLI.

A space is a root page (`parentId` null) with its own grants. Today the web app lists 18 sections in 3 groups from `lib/sections.ts`, with icons, TR/EN titles and labels in code and locales, and 404s any other root. After this change the sidebar and Overview list exactly the root pages that exist and the reader can see, in root `position` order, with the root page's own title and one generic icon. No group, slug, icon or title of a root is in frontend code. The live tree is then restructured into three spaces (ISMS, Technology, Company) with the CLI, which needs a new `page move` command and a backend move that may put a root under a page while carrying its grants to the target space.

Success: `oba kalkan page list` shows the roots `isms`, `technology`, `company` only; the sidebar shows those three for an OWNER; every moved page opens under its new path; every member keeps at least the level they held before on each moved page.

In scope: backend move of a root under a page with grant merge, CLI `oba kalkan page move`, CLI policy import path, frontend sidebar, section route, Overview, recent, breadcrumbs, set-up removal, locales, the runbook. Out of scope: a "New space" button (follow-up PR), redirects of old URLs, rewriting links in page bodies, making a page a root, group subjects.

## 2. User stories and acceptance criteria

```text
US-1 As a reader, I want the sidebar to list the spaces I can see, so that it matches the wiki.
```
- [ ] The sidebar shows Overview, then one tree row per visible root, ordered by `position`, labelled with the root's title in the content locale of the UI (`pageTitle`), each with the same generic icon, without group headings.
- [ ] A root the reader holds no level on is not listed (the tree endpoint already leaves it out).
- [ ] With no visible root the sidebar shows only Overview, Recent and Trash.
- [ ] No row offers "set up"; the "+" shows only on a root where the member holds EDIT.

```text
US-2 As a reader, I want `/{slug}` to open a space by its root slug, so that any root is reachable.
```
- [ ] `/{slug}` shows the tree of the root whose slug equals the segment (case ignored), for any root.
- [ ] A segment that fails `PAGE_SLUG_PATTERN` answers the route's 404.
- [ ] A slug with no visible root and no root of that slug in the member's trash shows the not-found view inside the shell; one in the trash still offers its restore.

```text
US-3 As a reader, I want the Overview to show my spaces, so that I see where the pages are.
```
- [ ] One flat list of cards, one per visible root in sidebar order: root title, page count, link to `/{slug}`. No group headings, no "Not set up".
- [ ] With no visible root, an empty state says there is no space to show yet.
- [ ] Recent changes (card and `/recent`) name the space by the root's title from the page tree, else by `rootSlug`.

```text
US-4 As an OWNER or ADMIN, I want to move a root under a page of another space, so that sections merge into spaces.
```
- [ ] `PATCH /kalkan/pages/{rootId}/position` with a `parentId` makes the root a child: its subtree follows, `root_id` of every descendant (deleted ones too) becomes the target's root.
- [ ] Every live grant on the moved root is revoked; each of those users ends with the higher of their moved-root level and their target-root level as a live grant on the target root.
- [ ] MANAGE on the moved root is checked first, then the ADMIN role: a hidden root answers 404 KLK_NOT_001; a caller below MANAGE gets 403 KLK_SEC_001 (`level=MANAGE`), also when not ADMIN; a MANAGE holder below ADMIN gets 403 KLK_SEC_001 (`role=ADMIN`). Below MANAGE on the target root: 403 KLK_SEC_001; hidden: 404 KLK_NOT_001.
- [ ] Target in the root's own subtree: 422 KLK_VAL_004 `OWN_SUBTREE`; deeper than 10: `TOO_DEEP`; slug taken under the target: 409 KLK_STA_001; stale version: 409 KLK_STA_002. Nothing changes on any refusal.
- [ ] A page to the top (`PAGE_TO_TOP`) is still refused.

```text
US-5 As an operator, I want `oba kalkan page move`, so that I can run the restructure from the CLI.
```
- [ ] `oba kalkan page move <path> --to <parent-path> [--position n]` moves a page or root under the parent; without `--position` it goes last.
- [ ] `oba kalkan page move <root> --position n` reorders a root; an API refusal prints its error and exits non-zero; `--json` prints the moved page detail.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `PATCH /kalkan/pages/{pageId}/position`, `movePage` | existing | `backend/src/main/java/com/korur/oba/apps/kalkan/page/controller/KalkanPageController.java:355` |
| `KalkanPageServiceImpl.movePage`, root refusal | existing | `.../kalkan/page/service/impl/KalkanPageServiceImpl.java:150`, `:158` |
| `KalkanPageService.movePage` Javadoc; `KalkanPageMoveRequest` Javadoc | existing | `.../kalkan/page/service/KalkanPageService.java:62`; `.../kalkan/page/dto/request/KalkanPageMoveRequest.java` |
| `REASON_ROOT_UNDER_PAGE`, `RESERVED_ROOT_SLUGS` | existing | `.../kalkan/page/constant/KalkanPageConstant.java:40`, `:62` |
| `KalkanPageMapperHelper.setParent` | existing | `.../kalkan/page/mapper/KalkanPageMapperHelper.java:87` |
| `KalkanPageRepository.updateDescendantRoot` | existing | `.../kalkan/page/repository/KalkanPageRepository.java:246` |
| `KalkanAccessQueryService.requireRootCreate` | existing | `.../kalkan/permission/service/impl/KalkanAccessQueryServiceImpl.java:86` |
| `KalkanPermissionService.grantCreator`; impl `replacePermissions`, `newGrant` | existing | `.../kalkan/permission/service/KalkanPermissionService.java:50`; `.../permission/service/impl/KalkanPermissionServiceImpl.java:59`, `:151` |
| `findByPage_IdOrderByCreatedAtAsc`, `softDeleteByIds` | existing | `.../kalkan/permission/repository/KalkanPagePermissionRepository.java:37`, `:83` |
| `VAL_PERMISSION_ON_CHILD` KLK_VAL_006; root slug fixed KLK_VAL_009 (`requireSlugChangeBelowRoot`, `KalkanPageServiceImpl.java:501`) | existing, unchanged | `.../kalkan/core/exception/enums/ExceptionDomainKalkanError.java:42`, `:45` |
| `KalkanPagePermissionServiceLogConstant`, `KalkanPageServiceLogConstant.PAGE_MOVED` | existing | `.../permission/constant/service/...LogConstant.java:31`, `.../page/constant/service/KalkanPageServiceLogConstant.java:36` |
| Live grant unique index `(page_id, user_id)`; `pages_root_ck` | existing | `backend/src/main/resources/db/migration/V1_2_98__Kalkan_Create_Schema.sql:117`, `:50` |
| `KalkanPermissionService.mergeIntoRoot` | new | modelled on `grantCreator` and `replacePermissions` |
| `client.MoveKalkanPage`, `KalkanPageMove` | new | `cli/oba/internal/dojo/client/kalkanpage.go:127` (`DeleteKalkanPage`); `Patch` at `client.go:202` |
| `page.Move` | new `cli/oba/internal/apps/kalkan/page/move.go` | `cli/oba/internal/apps/kalkan/page/delete.go`, `find.go:9`, `get.go:9` |
| `oba kalkan page move` | new `cli/oba/cmd/apps/kalkan/page/move.go`, `move_test.go` | `cmd/apps/kalkan/page/delete.go`; registered at `page.go:26` |
| `KalkanPoliciesPath = "policies"` | existing | `cli/oba/internal/apps/kazan/compliance/policy_import.go:17`; help at `cmd/apps/kazan/compliance/policy.go:281` |
| `kalkanKeyPattern` (item keys such as BM-07, no section slug) | existing, unchanged | `cli/oba/internal/apps/kazan/compliance/kalkan_key.go:14` |
| `SECTION_GROUPS`, `SECTION_ROOT_TITLES`, `isSectionSlug` | existing, deleted | `frontend/apps/kalkan/lib/sections.ts:9`, `:40`, `:50`; test `lib/sections.test.ts` |
| `SECTION_ICONS`, group loop | existing | `frontend/apps/kalkan/components/layout/kalkan-menu.tsx:44`, `:133` |
| Section route 404 | existing | `frontend/apps/kalkan/app/[locale]/(dashboard)/[section]/page.tsx:11`, `:25` |
| `SectionView`, set-up branch | existing | `frontend/apps/kalkan/features/sections/components/section-view.tsx:35`, `:93` |
| `useSectionRoot`, `useSetUpSection` | existing | `frontend/apps/kalkan/features/pages/hooks/use-section-root.ts:25`, `:41` |
| `setUpSection` rows | existing | `features/pages/components/page-tree-node.tsx:48`, `new-child-page-field.tsx:23`, `:59` |
| `SectionCards`, `sectionCounts` | existing | `features/overview/components/section-cards.tsx:15`, `features/overview/lib/section-counts.ts:17` |
| `sectionOfRootSlug` and its users | existing | `features/recent/lib/page-label.ts:8`, `features/recent/hooks/use-recent-columns.tsx:49`, `features/overview/components/recent-changes-card.tsx:57` |
| Root crumb, after-delete href | existing | `features/pages/components/page-breadcrumbs.tsx:44`, `features/pages/components/page-view.tsx:165` |
| `sectionHref(slug: SectionSlug)` | existing | `frontend/apps/kalkan/lib/routes.ts:4` |
| `findSectionRoot`, `pageTitle`; new `spaceRoots(pages)` beside them | existing / new | `features/pages/lib/page-tree.ts:32`, `:16`; modelled on `childrenOf` at `:23` |
| `NotFoundView` | existing | `frontend/apps/kalkan/components/layout/not-found-view.tsx:16` |
| Locales `sidebar.groups`, `sidebar.sections`, `sections.notSetUp`, `overview.notSetUp`, `pages.toast.sectionSetUp*` | existing, removed | `frontend/apps/kalkan/locales/{en,tr,nl}.json` (en: lines 8, 13, 66, 128, 100) |

## 4. Technical design

### 4.1 Domain

Kalkan page and permission domains. The page service calls the permission command service for the grant merge, as it already does for `grantCreator`. The CLI talks to the existing REST API only. The frontend reads the one cached page tree (`usePageTree`); no new endpoint.

### 4.2 Data model

No change. A space is a root page; its title is its TR/EN translation title; its order is `position` among roots. Grants stay on roots only (`VAL_PERMISSION_ON_CHILD`); revoked grants keep their row (soft delete) for the record.

### 4.3 Migrations

Not applicable. The restructure is data written through the API (section 6), not a migration.

### 4.4 API contract

`PATCH /kalkan/pages/{pageId}/position`, body unchanged `{ parentId: UUID|null, position: int >= 0, version: long }`, response `KalkanPageDetailResponse`. Changed rule: a root page with a non-null `parentId` is moved under that page instead of refused. Access and errors as in US-4. Controller `@Operation` and `@ApiResponses` text and `KalkanPageMoveRequest` Javadoc say: "a root may move under a page; its grants join the target root". `REASON_ROOT_UNDER_PAGE` is removed; the KLK_VAL_004 message stays.

### 4.5 Service layer

`KalkanPageServiceImpl.movePage`, root branch with `parentId` set, in the existing transaction:
1. `kalkanAccessQueryService.requireRootCreate(organizationId, user)`: an ADMIN decides which spaces exist.
2. `verifyLevel(organizationId, page, user, KalkanLevel.MANAGE)` replaces EDIT for this branch; `verifyLevel(organizationId, target, user, KalkanLevel.MANAGE)`.
3. The own-subtree, depth and slug-free checks of the child branch (extract the shared checks into one private helper).
4. Writes: `setParent(page, target)`, position, `writePage`, `updateDescendantRoot(page.getId(), page.getRootId())`, then `kalkanPermissionService.mergeIntoRoot(...)`. Log `PAGE_MOVED` plus a new `ROOT_MOVED_UNDER_PAGE` line.

```java
/** Moves the live grants of a root that became a child onto its new root; each user keeps the higher level. */
void mergeIntoRoot(User user, KalkanPage formerRoot, KalkanPage targetRoot);
```

Rules: read live grants of both roots (`findByPage_IdOrderByCreatedAtAsc`); per user of the former root, when the target has no grant or a lower one, revoke the target row (if any) and insert `newGrant(targetRoot, userId, level, user.getId())`; revoke every former-root grant with `softDeleteByIds(ids, user.getId(), now)`, revokes before inserts (unique live index). Grants are carried as they are (no ACTIVE-member re-check). New log constant `GRANTS_MERGED` (former root, target root, revoked, granted). Explicit Java, no streams (skill `java-explicit-code`).

### 4.6 Client

Web (`frontend/apps/kalkan`); internal names stay "section" to keep the diff small, user-facing text says "space".
- `page-tree.ts`: `spaceRoots(pages): PageListItem[]` = roots sorted by `position`. `findSectionRoot` stays.
- `lib/routes.ts`: `sectionHref(slug: string)`. `lib/sections.ts` and its test are deleted.
- `kalkan-menu.tsx`: one `SidebarGroup` (no label) mapping `spaceRoots(pages)` to `PageTreeNode` with `section = { label: pageTitle(root, locale), href: sectionHref(root.slug), icon: Folder }` (lucide `Folder` for every space). While the tree loads, only Overview shows. `SECTION_ICONS` and the set-up row go.
- `page-tree-node.tsx`, `new-child-page-field.tsx`: drop the `page: null` / `setUpSection` variants; `use-section-root.ts`: drop `useSetUpSection`, `useSectionRoot(slug: string)`.
- `[section]/page.tsx`: `notFound()` when the segment fails `PAGE_SLUG_PATTERN`; no `generateMetadata` (no server title for a root; the app title shows).
- `section-view.tsx`: `slug: string`; title = `pageTitle(root)`; branches "not set up" become `<NotFoundView className="py-16" />` when the tree and trash are loaded and neither holds the root; the trash restore stays.
- Overview: `sectionCounts(pages)` returns `{ root, pageCount }[]` in `spaceRoots` order; `SectionCards` renders one grid of cards, or `EmptyState` with `overview.empty`.
- Recent and breadcrumbs: name a root via `findSectionRoot(pages, rootSlug)` and `pageTitle`, else `rootSlug`; crumbs link roots to `sectionHref(root.slug)`; `page-view.tsx` after-delete goes to `sectionHref(rootSlug)` when known.
- Locales en/tr/nl: remove the keys listed in section 3; add `overview.empty` ("No space to show yet." / "Henüz gösterilecek alan yok." / "Nog geen ruimte om te tonen."); reword `overview.subtitle`, `overview.sectionsLabel` ("Spaces"), `sections.loading`, `sections.loadError`, `sections.inTrash.*` to "space".

CLI (Go, skill `go-convention`): `MoveKalkanPage(pageID string, in KalkanPageMove) (KalkanPageDetail, error)` with `KalkanPageMove{ParentID *string; Position int; Version int64}` (JSON `parentId`, `position`, `version`, `parentId` null for a root reorder). `page.Move(c, path, to string, position *int)`: resolves both paths exactly with `Find`, reads the version with `Get`, defaults the position to max(position)+1 over the target's live children, excluding the moved page, or 0 when there are none, so the page lands last even when positions have gaps (root reorder: required `--position`). Help text states that a root moved under a page loses its own grants to the target space. Policy import: replace the constant with a required `--from <path>` flag on `oba kazan compliance policy import`.

## 5. Access control

| Operation | Rule | Backend | Client |
|---|---|---|---|
| Read sidebar, Overview, space route | level on the root | tree endpoint returns only visible roots | lists only what the tree holds |
| Move a page inside or across spaces | MEMBER, EDIT on source and target root | unchanged | unchanged |
| Move a root under a page | MEMBER gate, ADMIN role, MANAGE on both roots | `requireRootCreate` + `verifyLevel(MANAGE)` x2 | no web entry; CLI only |
| Reorder a root | EDIT on the root | unchanged | CLI `--position` |

Tenant separation is unchanged: every lookup carries the organization id; a target in another organization answers 404.

## 6. Integration points

Runbook (operator, OWNER, after PR 1 and PR 2 are deployed and the CLI released). Record `oba kalkan page list` and `oba kalkan permission list <root>` for all 13 roots first.
1. `oba kalkan page put technology --title "Technology" --file - </dev/null`, then `--lang tr --title "Teknoloji"`; the same for `company` (Company / Şirket) and `company/legal` (Legal / Hukuk).
2. `oba kalkan page move access --to isms`, then `audits`, `management-reviews` to `isms`; `protection`, `infrastructure`, `monitoring`, `recommendations` to `technology`; `laws`, `incentives` to `company/legal`.
3. `oba kalkan page delete expirations --yes`, `oba kalkan page delete guides --yes` (both are empty roots).
4. `oba kalkan page move isms --position 0`, `technology --position 1`, `company --position 2`.
5. Check: `page list` shows 3 roots and depth at most 6 (deepest today: 4); `permission list` on each space shows the merged grants.

Upload bundles (`oba kalkan upload`) that push to a moved root's old path (such as `laws/...`) must be repointed; a push to a one-slug path would create a new root.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | coding-engineer | backend | Root-under-page move and grant merge | `KalkanPageServiceImpl`, `KalkanPageService`, `KalkanPermissionService(Impl)`, log constants, `KalkanPageConstant`, `KalkanPageController`, `KalkanPageMoveRequest` | none | 150 | 1 |
| 2 | full-stack-test-engineer | backend | Unit and IT tests | `KalkanPageServiceImplUnitTest`, `KalkanPermissionServiceImplUnitTest`, `KalkanPageControllerIT` | 1 | 300 | 1 |
| 3 | coding-engineer | CLI | Client, `page move`, policy `--from` | `kalkanpage.go`, `internal/apps/kalkan/page/move.go`, `cmd/apps/kalkan/page/move.go`, `page.go`, `policy_import.go`, `policy.go` | 1 (API) | 150 | 2 |
| 4 | full-stack-test-engineer | CLI | Tests | `kalkanpage_test.go`, `cmd/apps/kalkan/page/move_test.go`, policy import tests | 3 | 200 | 2 |
| 5 | coding-engineer | frontend | Space helpers, route, section view, Overview, recent, breadcrumbs | `page-tree.ts`, `routes.ts`, `[section]/page.tsx`, `section-view.tsx`, overview, recent, `page-breadcrumbs.tsx`, `page-view.tsx` | none | 280 | 3 |
| 6 | full-stack-test-engineer | frontend | Tests of unit 5 | `page-tree.test.ts`, `section-view.test.tsx`, overview and recent tests | 5 | 250 | 3 |
| 7 | coding-engineer | frontend | Sidebar, set-up removal, delete `lib/sections.ts`, locales | `kalkan-menu.tsx`, `page-tree-node.tsx`, `new-child-page-field.tsx`, `use-section-root.ts`, `locales/*.json` | 5 | 250 | 4 |
| 8 | full-stack-test-engineer | frontend | Sidebar tests | `kalkan-menu.test.tsx`, `new-child-page-field.test.tsx` | 7 | 300 | 4 |
| 9 | operator | data | Runbook of section 6 | production, via CLI | 1-4 deployed | 0 | none |

PR 1 ~450, PR 2 ~350, PR 3 ~530, PR 4 ~550 counted lines; deleted files count 0. Merge order 1, 2, then 3 and 4 (independent of the backend; land them after the runbook so the sidebar does not list 13 roots meanwhile).

## 8. Testing

Backend unit: root moved under a page sets parent and root id and calls `mergeIntoRoot`; ADMIN check before any write; MANAGE required on both roots; own subtree and depth refusals; `mergeIntoRoot` keeps a higher target level, raises a lower one (revoke + insert), adds a missing one, revokes every former grant, writes nothing for a root without grants. IT (Postgres): an ISMS-like target and a former root with a VIEW member and an EDIT member; after the move both read pages of the former subtree under the target, the former root's grants are revoked, `GET .../permissions` on the moved page answers KLK_VAL_006, a deleted descendant restores under the new root; MEMBER with MANAGE but not ADMIN gets 403.
CLI: client sends PATCH with `parentId` null for a reorder; `move` resolves paths, appends by default, prints JSON with `--json`, surfaces KLK_VAL_004; policy import without `--from` fails with a usage error.
Frontend: sidebar lists the roots of a fixture tree in position order with titles and no group label; a hidden root is absent; no "+" without EDIT; `/unknown` shows the not-found view; a root in the trash offers restore; Overview cards per root and the empty state; recent names the root by title.
Manual: OWNER sees 3 spaces after the runbook; a member with a former VIEW grant on `laws` can open `company/legal/laws/...`; a GUEST sees only spaces they hold a level on.

## 9. Non-functional requirements

No new request: sidebar, Overview and route read the cached tree; the merge touches the grants of two roots only. The sidebar keeps `SidebarMenu` semantics and the Overview region its `aria-label`.

## 10. Open questions and risks

Assumptions to confirm:
- A1 Grant merge: each user gets the highest level held on the former root or the target (option taken). Alternative: carry nothing and re-grant by hand with `oba kalkan permission grant`. Note: a VIEW grant on `laws` becomes VIEW on all of Company.
- A2 Moving a root under a page needs ADMIN plus MANAGE on both roots. Alternative: MANAGE on both only, which lets a non-admin dissolve a space.
- A3 Moved roots keep their slugs, so paths read `/company/legal/laws/...` and `/company/legal/incentives/...`, not `law`/`incentive`. Alternative: rename both slugs in the web editor after the move (no code).
- A4 Generic icon lucide `Folder` for every space; sidebar order is root `position`, set by the runbook to ISMS, Technology, Company.
- A5 The policy import gets a required `--from <path>` flag (no `policies` root exists and no POL page exists in the live tree). Alternatives: leave the constant (the command keeps answering 404), or remove the policy import command.
- A6 The space route has no server-side page title. Alternative: read the prefetched tree in `generateMetadata`.

Risks: upload bundles still targeting old root paths (section 6). `kalkan_key.go` needs no change: it matches item keys, not section slugs.

## Revisions

- US-4 and 4.5: the access checks of a root move run MANAGE on the moved root first, then the ADMIN role, so a hidden root answers 404 and does not reveal that it exists; a non-admin below MANAGE gets `level=MANAGE`, not `role=ADMIN`.
- 4.6: the default position of `oba kalkan page move` without `--position` is max(position)+1 over the target's live children, excluding the moved page, or 0 when there are none, instead of the child count, so the page lands last even when positions have gaps.
