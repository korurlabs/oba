# Spec: Folders for Otak documents

## 1. Summary

Feature `otak-document-folders`. Roles: organization members with Otak access (MEMBER and up) in the Otak web app and the oba CLI. Documents (`shrine.documents`, served at `/documents`) get a SharePoint-style library: nested folders that can be created, renamed, moved and deleted, documents that sit in one folder or at the root and can be moved. Folders are shown in the Documents list itself, as rows above the documents in the same table, and open in place with a breadcrumb, as the Kagi folder browser in Village does. The sidebar is unchanged. Success: a member files the organization's documents into folders and opens any folder from the list or the breadcrumb in one click.

In scope: backend folder CRUD and move, `folderId` on documents, the list filtered by folder, the folder rows, breadcrumb, "+ New" menu and dialogs on the Documents page, CLI commands. Out of scope: any sidebar change, document templates, per-folder permissions, drag and drop, multi-select bulk move, a recycle bin, search across folders from the web page.

## 2. User stories and acceptance criteria

```text
US-1 As a member, I want the Documents list to show folders as rows above the documents, so that I browse the library like SharePoint.
```
- [ ] The table lists the current folder's subfolders first (folder icon, name, last change and who made it; document-only columns blank), sorted by name (case ignored), then its documents in today's order.
- [ ] A click on a folder row, or Enter on its name link, opens the folder in place: URL `/documents?folder={id}`, page 1, search cleared. Browser back returns to the previous folder.
- [ ] Above the heading a breadcrumb "Documents > A > B" shows the way; every crumb but the last links to its folder, "Documents" to the root. The heading title is the current folder's name ("Documents" at the root).
- [ ] Folder rows appear on page 1 only; paging and the summary count documents.
- [ ] A search also narrows the folder rows by name; a relation, legal entity, type or language filter hides the folder rows.
- [ ] An empty folder shows "This folder is empty" with the "+ New" menu; loading and errors use today's states; an unknown or foreign `folder` id shows the not-found state with a link to the root.

```text
US-2 As a member, I want to create, rename, move and delete folders, so that I can organise documents.
```
- [ ] The toolbar's "New document" button becomes a "+ New" menu with "New folder" and "New document"; each folder row has a menu with "Rename", "Move" and "Delete".
- [ ] "New folder" creates a child of the current folder; name 1 to 100 characters, trimmed, no `/` or `\`.
- [ ] A sibling with the same name (case ignored) refuses with 409 `DOC_STA_003` and the form shows it on the name field.
- [ ] Move opens a folder picker (tree plus "Documents" root); it refuses the folder itself or a target inside its own subtree, which would make a cycle (422 `DOC_VAL_006`); the picker hides those targets. Folders nest without a depth limit.
- [ ] Delete of a folder holding subfolders or documents refuses with 409 `DOC_STA_004` (the dialog says so before the call); an empty folder is deleted after a confirmation. An organization may hold any number of folders.

```text
US-3 As a member, I want to put a document in a folder, so that it is filed where it belongs.
```
- [ ] "New document" inside a folder creates the document in that folder.
- [ ] Each document row has a menu with "Move to folder", which opens the folder picker; saving moves the document and refreshes the list, the folder counts and the detail.
- [ ] The document detail page shows the folder breadcrumb. Moving needs WRITE on the document's relation, as editing it does.

```text
US-4 As a CLI user, I want folder commands, so that I can file documents from the terminal.
```
- [ ] `oba document folder list|create|rename|move|delete` and `oba document move <documentId> --folder <id|root>` work as in 4.6.
- [ ] `oba document list` without `--folder` lists every document as today; `--folder` narrows it.

Access for every story: GUEST and members without Otak access get 403; a folder or document of another organization answers 404.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `DocumentController` `/documents` | existing | `backend/src/main/java/com/korur/oba/shrine/document/controller/document/DocumentController.java:85` |
| `Document` entity | existing | `backend/.../shrine/document/entity/document/Document.java:61` |
| `DocumentServiceImpl.create`, `update`, `verifyOwner` | existing | `backend/.../shrine/document/service/document/impl/DocumentServiceImpl.java:88`, `:134`, `:267` |
| `DocumentQueryServiceImpl.list` (Otak access check) | existing | `backend/.../shrine/document/service/document/impl/DocumentQueryServiceImpl.java:67` |
| `DocumentQueryRequest`, `DocumentSpecification.filterBy` | existing | `backend/.../shrine/document/dto/request/document/DocumentQueryRequest.java:27`, `specification/document/DocumentSpecification.java:86` |
| `DocumentCreateRequest`, `DocumentListResponse` (`updatedBy` embedded user), `DocumentMapperHelper.toListResponses`, `displayNames` | existing | `dto/request/document/DocumentCreateRequest.java:41`, `dto/response/document/DocumentListResponse.java:35`, `:84`, `mapper/document/DocumentMapperHelper.java:63`, `:157` |
| `ExceptionDomainDocumentError` (last codes `DOC_NOT_002`, `DOC_STA_002`, `DOC_VAL_005`) | existing | `backend/.../shrine/document/exception/ExceptionDomainDocumentError.java:26` |
| `ResourceAccessType.RELATION` (OTAK, MEMBER) | existing | `backend/.../shrine/access/enums/ResourceAccessType.java:40` |
| `OrganizationAccessService.verifyOrganizationAccess(org, user, role, app)` | existing | `backend/.../shrine/organization/service/OrganizationAccessService.java:53` |
| Kalkan tree move model: `KalkanPageValidator.ensureFitsUnder` (its subtree check only, not its depth limit), move endpoint | existing | `apps/kalkan/page/validator/KalkanPageValidator.java:46`, `controller/KalkanPageController.java:355` |
| `shrine.documents` DDL | existing | `backend/src/main/resources/db/migration/V1_2_131__Shrine_Create_Documents_And_Move_Document_Templates.sql:133` |
| `V1_2_205__Shrine_Create_Document_Folders.sql` | new | modelled on `V1_2_131__...sql`; unique index as `V1_2_98__Kalkan_Create_Schema.sql:115` |
| `DocumentFolder` entity, `DocumentFolderRepository`, `DocumentFolderController`, `DocumentFolderService(Impl)`, `DocumentFolderQueryService(Impl)`, `DocumentFolderValidator`, `DocumentFolderMapper(Helper)`, DTOs, constants | new | sub-packages `folder/` beside `document/` and `template/` in `shrine/document/` (as `controller/template/`) |
| `DocumentsView`, documents page, filters, API routes, keys | existing | `frontend/apps/otak/features/documents/components/documents-view.tsx:57`, `app/[locale]/(dashboard)/documents/page.tsx:23`, `features/documents/lib/document-filters.ts:13`, `lib/api-routes.ts:30`, `features/documents/hooks/query-keys.ts:9` |
| `useDocumentColumns` (title, relation, legal entity, type, language, updatedAt, snapshotCount) | existing | `frontend/apps/otak/features/documents/hooks/use-document-columns.tsx:17` |
| Otak `DataTable<T>` (one row type, `getRowId`, `onRowClick`), `ListToolbar` `create` slot, row actions column pattern | existing | `frontend/apps/otak/components/data-table.tsx:78`, `frontend/packages/ui/sky/list-toolbar.tsx:33`, `frontend/apps/otak/features/outreaches/hooks/use-outreach-columns.tsx:165` |
| Sky `DropdownMenu`, shadcn `Breadcrumb`, Kalkan `PageBreadcrumbs` | existing | `frontend/packages/ui/sky/dropdown-menu.tsx:212`, `frontend/packages/ui/src/components/breadcrumb.tsx:7`, `frontend/apps/kalkan/features/pages/components/page-breadcrumbs.tsx:28` |
| `features/document-folders/` (schemas, api, hooks, lib, components), `features/documents/lib/document-library-rows.ts` | new | modelled on `features/documents/` |
| UI reference: Kagi `FolderBrowser` (one table, `FolderRow` union with folders first, `FolderItemColumn` blank for folders, one "+ New" menu), `FolderRowActions`, `FolderBreadcrumbs`, `FolderTreePicker` | external (Village repo) | `village/projects/kagi/frontend/apps/portal/features/folders/components/folder-browser.tsx:504`, `:156`, `:140`, `:350`; `folder-row-actions.tsx:41`; `folder-breadcrumbs.tsx:35`; `folder-tree-picker.tsx:301` |
| CLI `oba document`, `list`, `create`, client; new `document_folder*.go`, `document_move.go`, `internal/shrine/documentfolder/`, `internal/dojo/client/documentfolder.go` (as `document_template*.go`) | existing, new | `cli/oba/cmd/shrine/document.go:17`, `document_list.go:21`, `document_create.go:31`, `internal/dojo/client/document.go:83` |

Home for folders: the shrine document domain, because documents live there and are organization records used by apps (`DocumentController.java:60`). `apps/otak` was considered and rejected: the folder table must reference `shrine.documents`. Kagi's backend folder model (`village/projects/kagi/backend/.../domain/folder/entity/KagiFolder.java:70`: slug, materialized `path`, system roots per library, per-folder grants) lives in another repository on other base classes; it is a UI reference only (assumption 10).

## 4. Technical design

### 4.1 Domain

`shrine/document`, new `folder` sub-packages. `DocumentServiceImpl` reaches folders only through `DocumentFolderQueryService`; `DocumentFolderService.delete` asks `DocumentQueryService.existsInFolder` for the emptiness check. Access uses `OrganizationAccessService` with `ResourceAccessType.RELATION`'s app and roles, as the list does today.

### 4.2 Data model

`DocumentFolder extends BaseEntity` (`shrine.document_folders`): `organizationId` UUID not null, not updatable; `parentId` UUID nullable (null = root level; a plain column, like `Document.entityId`, the tree is read flat); `name` String 100 not null, trimmed; `createdById`, `updatedById` UUID not null. `Document` gains `folderId` UUID nullable (null = root).

### 4.3 Migrations

`V1_2_205__Shrine_Create_Document_Folders.sql` (take the next free number at merge time):
- `shrine.document_folders`: `id` UUID pk default `gen_random_uuid()`, `organization_id` UUID not null, `parent_id` UUID null, `name` VARCHAR(100) not null, `created_by_id`, `updated_by_id` UUID not null, `created_at`, `updated_at` TIMESTAMPTZ not null default now.
- Constraints: `document_folders_organization_id_fk` ON DELETE CASCADE; `document_folders_id_organization_id_uk` UNIQUE (id, organization_id); `document_folders_parent_id_organization_id_fk` (parent_id, organization_id) → (id, organization_id), NO ACTION (an organization delete removes all in one statement; a lone delete of a parent is refused); `document_folders_name_check` `name = btrim(name) AND name <> ''`.
- Unique index `document_folders_organization_id_parent_id_name_uk` on (organization_id, parent_id, lower(name)) NULLS NOT DISTINCT; index `document_folders_parent_id_idx`.
- `shrine.documents.folder_id` UUID null, `documents_folder_id_organization_id_fk` (folder_id, organization_id) → document_folders (id, organization_id), NO ACTION; index `documents_folder_id_idx`. Existing rows keep null (root).

### 4.4 API contract

All under `@RequiredUserAccess(OrganizationMemberRole.MEMBER)`, `X-Organization-ID` header, `CustomResponse` envelope, errors through `GlobalExceptionHandler`.

| Method and path | Request | Response | Errors |
|---|---|---|---|
| `GET /document-folders` | none | 200 `List<DocumentFolderResponse>`, all folders of the organization, by name | 403 |
| `POST /document-folders` | `DocumentFolderCreateRequest` | 201 `DocumentFolderResponse` | 404 `DOC_NOT_003` parent, 409 `DOC_STA_003`, 422 |
| `PUT /document-folders/{folderId}` | `DocumentFolderRenameRequest` | 200 | 404, 409 `DOC_STA_003`, 422 |
| `PATCH /document-folders/{folderId}/parent` | `DocumentFolderMoveRequest` | 200 | 404, 409 `DOC_STA_003`, 422 `DOC_VAL_006` |
| `DELETE /document-folders/{folderId}` | none | 204 | 404, 409 `DOC_STA_004` |
| `PATCH /documents/{documentId}/folder` | `DocumentFolderAssignRequest` | 200 `DocumentDetailResponse` | 403 owner, 404 doc or folder |
| `GET /documents` | adds `folderId` UUID, `rootOnly` Boolean | items add `folderId` | 404 `DOC_NOT_003`; 422 both given |
| `POST /documents` | adds optional `folderId` | detail adds `folderId` | 404 `DOC_NOT_003` |

```text
DocumentFolderResponse(UUID id, UUID parentId, String name, long documentCount,
                       DocumentUserEmbeddedResponse updatedBy, Instant updatedAt)
DocumentFolderCreateRequest(@NotBlank @Size(max=100) @Pattern(no / or \) String name, UUID parentId)
DocumentFolderRenameRequest(@NotBlank @Size(max=100) @Pattern String name)
DocumentFolderMoveRequest(UUID parentId)      // null = root
DocumentFolderAssignRequest(UUID folderId)    // null = root
```
`GET /documents`: neither param lists every document (today's behaviour, CLI default); `folderId` lists that folder's direct documents; `rootOnly=true` lists documents without folder. New error codes: `DOC_NOT_003` folder not found, `DOC_STA_003` name taken, `DOC_STA_004` not empty, `DOC_VAL_006` move into itself or its own subtree (errorValues `folderId`, `parentId`).

### 4.5 Service layer

```text
DocumentFolderQueryService: List<DocumentFolderResponse> list(User, UUID organizationId); DocumentFolder getEntity(UUID organizationId, UUID folderId)
DocumentFolderService: create(UUID org, User, DocumentFolderCreateRequest); rename(UUID org, User, UUID folderId, DocumentFolderRenameRequest);
                       move(UUID org, User, UUID folderId, DocumentFolderMoveRequest); void delete(UUID org, User, UUID folderId)
DocumentService (added): DocumentDetailResponse assignFolder(UUID org, User, UUID documentId, DocumentFolderAssignRequest)
DocumentQueryService (added): boolean existsInFolder(UUID organizationId, UUID folderId)
```
Rules: every method first checks role and Otak app (`verifyOrganizationAccess` with `RELATION.minimumRole(READ or WRITE)` and `getApp()`); writes are `@Transactional`, reads `readOnly`. Folder lookups use `findByIdAndOrganizationId` (404 for foreign ids). `DocumentFolderValidator.ensureFitsUnder` mirrors Kalkan: walk ancestors of the target from the flat list of the organization's folders (one query), refuse the folder itself or its own subtree, refuse a name taken among new siblings. There is no depth or folder-count check. A unique-index violation on a race maps to `DOC_STA_003`. `documentCount` comes from one grouped count query per list call; `updatedBy` names come in one batch, as `DocumentMapperHelper.displayNames`. `assignFolder` checks WRITE on the owner through `verifyOwner`, then the folder, then saves with `updatedById`. Logging through `LoggingService` with log constants (start and end lines per public method).

### 4.6 Client

Web (`frontend/apps/otak`), the Kagi `FolderBrowser` pattern on Otak's own table and toolbar:
- `features/document-folders/`: `schemas/index.ts` (zod for 4.4; name rule as backend), `api/index.ts` (routes `documentFolders.list|detail|parent` and `documents.folder(id)` in `lib/api-routes.ts`), `hooks/use-document-folders.ts` (key `DOCUMENT_FOLDER_KEYS.all(org)`; mutations invalidate folders and `DOCUMENT_KEYS.all`), `lib/folder-tree.ts` (children sorted by name, ancestors, subtree), components `folder-breadcrumb.tsx` (as `PageBreadcrumbs`), `folder-row-actions.tsx`, `document-new-menu.tsx`, `folder-form-dialog.tsx` (create, rename), `folder-picker-dialog.tsx` (tree; move folder, move document), `folder-delete-dialog.tsx`.
- `features/documents/lib/document-library-rows.ts` (new) builds the table rows, typed `DocumentLibraryRow = { kind: "folder"; folder: DocumentFolder } | { kind: "document"; document: DocumentListItem }`: subfolders of the current folder, name-filtered by the search and left out on pages after 1 or under a popover filter, then the page's documents.
- `use-document-columns.tsx` becomes `ColumnDef<DocumentLibraryRow>`: the title column shows a folder icon and a link to `?folder={id}` for folders, today's link for documents; relation, legal entity, type, language and snapshot count stay blank for folders; `updatedAt` uses `useEditedText` for both; a new `actions` column (pattern `use-outreach-columns.tsx:165`) holds a sky `DropdownMenu`: Rename, Move, Delete for folders, "Move to folder" for documents.
- `document-filters.ts` gains `folder: parseAsString`; `toDocumentQuery` sends `folderId` or `rootOnly=true`. `documents/page.tsx` prefetches the folder list too.
- `documents-view.tsx`: breadcrumb above `PageHeading`, title from the current folder; `create={<DocumentNewMenu/>}`; `getRowId` `${kind}:${id}`; `onRowClick` opens a folder with `setFilters({ folder, page: 1, search: null })` and a document as today; not-found state when the folder id is missing from the loaded list or the list answers `DOC_NOT_003`. `document-create-dialog.tsx` sends the current folder; `document-detail-view.tsx` shows the breadcrumb.
- i18n keys in `locales/en.json`, `nl.json`, `tr.json` under `documents.folders.*`.

CLI (`cli/oba`): `oba document folder list` (tree printed indented: NAME, DOCUMENTS, ID), `create <name> [--parent <id>]`, `rename <folderId> <name>`, `move <folderId> --parent <id|root>`, `delete <folderId>`; `oba document move <documentId> --folder <id|root>`; `--folder <id|root>` on `list` and `create`. Ids are exact (no partial match for writes, skill `go-convention`).

## 5. Access control

| Operation | Rule | Enforcement |
|---|---|---|
| List folders, list documents by folder | MEMBER + Otak app | `@RequiredUserAccess(MEMBER)`, `verifyOrganizationAccess(..., RELATION READ role, OTAK)` |
| Create, rename, move, delete folder | MEMBER + Otak app | same with WRITE role (MEMBER) |
| Move or create document in folder | WRITE on the relation | existing `verifyOwner`, plus folder in the organization |

Folders inherit Otak access; there are no per-folder grants. Tenant separation: every query filters `organization_id`; composite FKs keep a document and a child in their folder's organization. The web hides nothing beyond today (every Otak user is a member); the CLI relies on backend refusals.

## 6. Integration points

Relation delete (`deleteDocumentsByEntity`) and document delete are unchanged; deleting documents can leave empty folders. Mail snapshots are unaffected. The sidebar (`OtakAppShell` `sections`) is untouched. The CLI and web regenerate nothing: types are hand-written (Go structs, zod).

## 7. Implementation units

The backend is built and committed (`023ed237d..995a85e08` on `8bf0cc8eb`) and ships unchanged, cut into the stacked PRs B1 to B14. Every size in this section is measured: counted lines of each pushed part branch against the one before it, with `.github/actions/pr-size-limit/count-lines.sh`. The backend parts total 6136 (the commits measure 6124, 2061 main and 4063 test; partial files add the rest). Paths: `M` = `backend/src/main/java/com/korur/oba/shrine/document/`, `T` = `backend/src/test/java/com/korur/oba/shrine/document/`. "@commit" is the file as that commit leaves it; "(part: X)" is only member or test class X, and a later PR adds the rest of that file in its final form.

Role for B1 to B14: coding-engineer, scope backend, cutting the commits without changing code. Each PR passes `mvn -o -q test-compile` and its tests on top of the PRs before it, and was re-measured before push. B12 (547) stays whole; above 550 it would have split into its validator part and its service part.

| PR | Unit | Files | Needs | Lines |
|---|---|---|---|---|
| B1 | Schema, entity, read queries | `backend/src/main/resources/db/migration/V1_2_205__Shrine_Create_Document_Folders.sql`; M `entity/folder/DocumentFolder.java`, `repository/folder/DocumentFolderRepository.java` @`233f69d87`, `dto/projection/folder/DocumentFolderCountProjection.java`; T `repository/folder/integration/DocumentFolderSchemaIT.java` | main | 451 |
| B2 | Folder response, list mapper | M `dto/response/folder/DocumentFolderResponse.java`, `mapper/folder/DocumentFolderMapper.java` @`233f69d87`, `constant/service/folder/DocumentFolderServiceLogConstant.java` @`233f69d87`; T `mapper/folder/DocumentFolderMapperUnitTest.java` @`a338fe5d0` | B1 | 428 |
| B3 | Query service, folder lookup, error codes | M `service/folder/DocumentFolderQueryService.java`, `service/folder/impl/DocumentFolderQueryServiceImpl.java`, `validator/folder/DocumentFolderValidator.java` @`233f69d87`, `exception/ExceptionDomainDocumentError.java`, `constant/folder/DocumentFolderExceptionLogConstant.java` @`233f69d87`; T `service/folder/impl/DocumentFolderQueryServiceImplUnitTest.java`, `validator/folder/DocumentFolderValidatorUnitTest.java` @`a338fe5d0` | B2 | 499 |
| B4 | `GET /document-folders` | M `controller/folder/DocumentFolderController.java`, `constant/controller/folder/DocumentFolderControllerLogConstant.java`, `DocumentFolderControllerResponseConstant.java`, all @`233f69d87`; T `controller/folder/DocumentFolderControllerUnitTest.java` @`a338fe5d0`, `controller/folder/integration/DocumentFolderListIT.java` | B3 | 425 |
| B5 | Sibling name rules, `toResponse`, one-folder count | M `DocumentFolderValidator.java`, `DocumentFolderRepository.java`, `DocumentFolderMapper.java`, `DocumentFolderExceptionLogConstant.java`, `constant/folder/DocumentFolderConstant.java`, all @`90900f456`, `DocumentFolderServiceLogConstant.java` (part: `MAPPING_FOLDER`, `FOLDER_MAPPED`, which `toResponse` needs); T `DocumentFolderValidatorUnitTest.java`, `DocumentFolderMapperUnitTest.java`, both @`12db18226` | B4 | 385 |
| B6 | Create service | M `dto/request/folder/DocumentFolderCreateRequest.java`, `service/folder/DocumentFolderService.java` (part: `create`), `service/folder/impl/DocumentFolderServiceImpl.java` @`90900f456` without `rename`, `DocumentFolderServiceLogConstant.java` (part: create); T `service/folder/impl/DocumentFolderServiceImplUnitTest.java` (part: class header, `Create`) | B5 | 433 |
| B7 | `POST /document-folders` | M `DocumentFolderController.java` and its two constants (part: create); T `DocumentFolderControllerUnitTest.java` (part: create handler, `CreateDocumentFolder`), `controller/folder/integration/DocumentFolderWriteIT.java` (part: setup, the 14 create tests) | B6 | 337 |
| B8 | Rename service, `PUT /document-folders/{folderId}` | M `dto/request/folder/DocumentFolderRenameRequest.java`; `DocumentFolderService.java`, `DocumentFolderServiceImpl.java`, `DocumentFolderController.java`, the three constants to @`90900f456`; T `DocumentFolderServiceImplUnitTest.java`, `DocumentFolderControllerUnitTest.java`, `DocumentFolderWriteIT.java` to @`12db18226` | B7 | 519 |
| B9 | `folderId` on documents, create in a folder | M `entity/document/Document.java`, `dto/response/document/DocumentDetailResponse.java`, `DocumentListResponse.java`, `dto/request/document/DocumentCreateRequest.java`, `service/document/DocumentService.java` (part: create Javadoc), `service/document/impl/DocumentServiceImpl.java` (part: folder field, `create`, `verifyFolder`), `controller/document/DocumentController.java` (part: create description); T `service/document/impl/DocumentServiceImplUnitTest.java` (part: constructor, the 4 folder tests of `Create`), `controller/document/integration/DocumentFolderAssignIT.java` (part: setup, the 3 create tests) | B8 | 258 |
| B10 | List filter `folderId`, `rootOnly` | M `dto/request/document/DocumentQueryRequest.java`, `specification/document/DocumentSpecification.java`, `constant/document/DocumentConstant.java`, `service/document/DocumentQueryService.java` (part: list Javadoc), `service/document/impl/DocumentQueryServiceImpl.java` (part: folder field, `verifyFolderFilter`), `DocumentController.java` (part: list description); T `dto/request/document/DocumentQueryRequestValidationUnitTest.java`, `service/document/impl/DocumentQueryServiceImplUnitTest.java` (part: constructor, `ListDocuments`), `DocumentFolderAssignIT.java` (part: the 7 list tests) | B9 | 369 |
| B11 | `PATCH /documents/{documentId}/folder` | M `dto/request/folder/DocumentFolderAssignRequest.java`, `constant/service/document/DocumentServiceLogConstant.java`, `constant/controller/document/DocumentControllerLogConstant.java`, `DocumentControllerResponseConstant.java`; `DocumentService.java`, `DocumentServiceImpl.java`, `DocumentController.java` to @`d8a188131`; T `controller/document/DocumentControllerUnitTest.java`, `DocumentServiceImplUnitTest.java` (part: `AssignFolder`), `DocumentFolderAssignIT.java` to @`7be30fa14` | B10 | 464 |
| B12 | Move service: subtree check, tree lock | M `dto/request/folder/DocumentFolderMoveRequest.java`, `DocumentFolderValidator.java` (part: `ensureFitsUnder`, `isInsideSubtree`), `DocumentFolderRepository.java` (part: `findAllOfOrganizationForUpdate`), `DocumentFolderService.java`, `DocumentFolderServiceImpl.java` (part: `move`), `DocumentFolderExceptionLogConstant.java`, `DocumentFolderServiceLogConstant.java` (part: move); T `DocumentFolderValidatorUnitTest.java` (part: `EnsureFitsUnder`), `DocumentFolderServiceImplUnitTest.java` (part: `Move`) | B11 | 547 |
| B13 | Delete service, `existsInFolder` | M `repository/document/DocumentRepository.java`, `DocumentQueryService.java`, `DocumentQueryServiceImpl.java` (part: `existsInFolder`); `DocumentFolderValidator.java`, `DocumentFolderRepository.java`, `DocumentFolderService.java`, `DocumentFolderServiceImpl.java`, `DocumentFolderConstant.java`, both log constants to @`4b55f886f`; T `DocumentQueryServiceImplUnitTest.java` (part: `ExistsInFolder`); `DocumentFolderValidatorUnitTest.java`, `DocumentFolderServiceImplUnitTest.java` to @`995a85e08` | B12 | 473 |
| B14 | `PATCH /document-folders/{folderId}/parent`, `DELETE /document-folders/{folderId}` | M `DocumentFolderController.java` and its two constants @`4b55f886f`; T `DocumentFolderControllerUnitTest.java` @`995a85e08`, `controller/folder/integration/DocumentFolderMoveDeleteIT.java` | B13 | 548 |

CLI and web parts, role coding-engineer, each with its tests; each branches from the part before it, and c01 and w01 from B14. `C` = `cli/oba/`, `W` = `frontend/apps/otak/`; every file is new unless a line is cited or it is marked "M" (modified).

| PR | Unit | Files | Needs | Lines |
|---|---|---|---|---|
| c01 | Folder client and types, tree print, `oba document folder list` | C `internal/dojo/client/documentfolder.go` (list), `internal/shrine/documentfolder/documentfolder.go`, `list.go`, `list_test.go`, `cmd/shrine/document_folder.go`, `document_folder_list.go`, `document_folder_test.go`; `cmd/shrine/document.go:17` (add command) | B14 | 346 |
| c02 | `folder create`, `rename`, `delete` | C client (3 calls), `internal/shrine/documentfolder/write.go`, `write_test.go`, `cmd/shrine/document_folder_create.go`, `_rename.go`, `_delete.go`, M `document_folder.go`, `document_folder_test.go` | c01 | 547 |
| c03 | `root` keyword, `folder move`, `document move`, `--folder` on list and create; folder ids matched with case ignored in `documentfolder.Find` (`write.go`), so an upper-case id finds its folder before a delete | C client (2 calls, list param; M `internal/dojo/client/document.go`), `internal/shrine/documentfolder/move.go`, `move_test.go`, M `write.go`, `internal/shrine/document/list.go`, `create.go` and tests, `cmd/shrine/document_folder_move.go`, `document_move.go`, `document_list.go:21`, `document_create.go:31`, M `document.go`, `document_folder.go`, `document_folder_test.go`, `document_test.go` | c02 | 488 |
| w01 | Data layer, folder error texts | W `lib/api-routes.ts:30`, `features/document-folders/schemas/index.ts`, `schemas.test.ts`, `api/index.ts`, `hooks/query-keys.ts`, `hooks/use-document-folders.ts`, `features/documents/schemas/index.ts` (`folderId`) and test, `features/documents/lib/document-error.ts:5` and test (DOC_NOT_003, DOC_STA_003, DOC_STA_004, DOC_VAL_006), M `features/attachments/lib/document-snapshots.test.ts` (fixture) | B14 | 439 |
| w02 | Tree helpers, library rows, `folder` filter, prefetch | W `features/document-folders/lib/folder-tree.ts`, `prefetch.ts`, tests; `features/documents/lib/document-library-rows.ts`, test; `document-filters.ts:13`, `:31` and test; `app/[locale]/(dashboard)/documents/page.tsx:23` | w01 | 436 |
| w03 | Breadcrumb component | W `features/document-folders/components/folder-breadcrumb.tsx`, test | w02 | 181 |
| w04 | Folder rows in the table, navigation, title, not-found | W `hooks/use-document-columns.tsx:17`, `components/documents-view.tsx:57`, `documents-view.test.tsx`, `locales/en.json`, `nl.json`, `tr.json` | w03 | 551 |
| w05 | Folder path on the detail page | W M `features/documents/components/document-detail-view.tsx`, test | w04 | 170 |
| w06 | "+ New" menu, folder form, new document in the open folder | W `document-new-menu.tsx`, `folder-form-dialog.tsx`, tests, `folder-menus.test.tsx`; M `document-create-dialog.tsx`, `documents-view.tsx`, `documents/[id]/page.tsx`, documents schemas, locales | w05 | 499 |
| w07 | Rename from the folder row menu | W `folder-row-actions.tsx`, test; M `use-document-columns.tsx`, `documents-view.test.tsx`, locales | w06 | 159 |
| w08 | Folder picker, Move folder, "Move to folder" | W `folder-picker-dialog.tsx`, test, `document-row-actions.tsx`; M `folder-row-actions.tsx`, `use-document-columns.tsx`, tests, locales | w07 | 555 |
| w09 | Delete folder dialog | W `folder-delete-dialog.tsx` on `ConfirmDialog` (`components/confirm-dialog.tsx:29`, M), test; M `folder-row-actions.tsx`, tests, locales | w08 | 273 |

Merge order: the spec, then B1 to B14 as one stack; then the CLI stack c01 to c03 (1381 lines) and the web stack w01 to w09 (3263 lines), independent of each other. Each part is rebased onto `main` after the part before it merges. 27 parts: the spec, 14 backend, 3 CLI, 9 web. No two neighbours fit together under 600. w02, w03 and w04 merge back to back (section 10).

## 8. Testing

Backend unit: validator (move into itself, into a descendant, to the root, sibling name case-insensitive, root siblings), service (delete non-empty refusal, assign checks WRITE on owner). Integration (Postgres): CRUD round trip, foreign-organization ids answer 404, GUEST 403, unique index race maps to 409, organization delete removes folders and documents, list with `folderId`, `rootOnly`, neither, and both (422), counts and `updatedBy`. Web (vitest): `folder-tree.ts` helpers; `document-library-rows.ts` (folders first by name, page 2 and popover filter drop them, search narrows them); columns render blanks and the right menu per kind; row click on a folder sets `folder`, resets page and search; breadcrumb and title; not-found; dialogs map error codes to fields; picker hides own subtree. CLI: command tests with a fake server as in `document_test.go`, `root` keyword. Manual per story: US-1 to US-4 as a MEMBER, plus a GUEST and a member without Otak access; check the sidebar is unchanged.

## 9. Non-functional requirements

The folder list is one query plus one count query and returns every folder of the organization, unpaged; rows and the picker tree are built client side. Without a count limit this stays fast for the few thousand folders an organization plausibly holds. Folder rows open by keyboard through the name link; menus and picker nodes are buttons with `aria-label` and `aria-expanded`. Folder names are rendered as text, never HTML.

## 10. Open questions and risks

Assumptions to confirm (point, option taken, what the alternative changes):
1. Folder URL: `/documents?folder={id}` in the nuqs filters; Kagi's slug paths (`/documents/a/b`) would need a slug column unique per parent, redirects on rename, and a catch-all route beside `/documents/[id]`.
2. Permissions: folders inherit Otak access, no per-folder grants; per-folder grants (as Kagi has) would need a grants table and filtering on every list, roughly doubling the backend.
3. Delete: a non-empty folder is refused; alternative: recursive delete (documents and blobs gone) or moving contents to the parent.
4. One folder per document (`folder_id`); alternative: many-to-many links, which breaks the breadcrumb model.
5. Root: no root row; `folder_id` null is "Documents". No depth limit and no folder-count limit (user decision); adding either later is a new error code, a validator check and a picker rule, with no schema change.
6. Search and filters stay within the current folder; library-wide search stays on the CLI. Alternative: search across folders with a path column (Kagi recurses on search).
7. CLI: commands live under `oba document` (the real command, `document.go:19`), not `oba otak document`.
8. Templates are out of scope; they could reuse the folder table with an owner-kind column later.
9. Folder rows show on page 1 only; alternative: on every page, which repeats them above each page of documents.
10. Backend keeps the parent-id model above, not Kagi's slug and materialized-path model, which lives in another repository and needs system roots and grants Otak does not have.

Risks: turning the document columns into a union row touches the whole Documents table (covered by `documents-view.test.tsx` in w04 and the column tests of w07 and w08); the migration number may be taken by another branch before merge; with no folder limit, an organization with a very large tree loads it whole on every Documents page (paging the folder list would fix it later); w02 makes `toDocumentQuery` send `rootOnly=true` at the root, but folder rows only arrive in w04, so between those merges the web Documents page hides filed documents. Constraint: w02, w03 and w04 merge back to back, and no release tag is cut between w02 and w04 (production deploys only from a `v*` tag).

## Revisions
- 2026-12-11: Placement changed after the user rejected the sidebar tree. Superseded: US-1 "folder tree under Document in the sidebar", a new `OtakMenu` passed through `SkyAppShell` `menu` instead of `sections` (Kalkan `KalkanMenu` and `PageTreeNode` pattern), a separate subfolder list above the table, unit 9 (sidebar tree, 450 lines) and its risk of touching every navigation item. Now: folders are rows of the Documents table, opened in place with a breadcrumb, following the Kagi folder browser in Village; the sidebar is unchanged. `DocumentFolderResponse` gains `updatedBy` for the "modified by" column. PRs re-split into 9 so that every PR carries its own tests.
- 2026-12-11: The user removed the depth limit (10 levels) and the folder-count limit (1000 per organization) to keep the PRs simple. Removed: `MAX_DEPTH`, error code `DOC_STA_005` and the `reason` (`TOO_DEEP`, `OWN_SUBTREE`) and `maxDepth` values of `DOC_VAL_006` (it now carries `folderId` and `parentId`), the depth and count checks in validator and service, the depth helper in `folder-tree.ts` and the picker's depth rule, their acceptance criteria and tests. Kept: `DOC_VAL_006` for a move into the folder itself or its own subtree, which prevents a cycle. No code gap results (`DOC_STA_005` was the last new one). Estimates lowered; still nine PRs, since no adjacent pair fits under 600 lines.
- 2026-12-11: The backend was built and measured at 6124 counted lines (1954, 1567, 1139 and 1464 for the four planned PRs, against estimates of 540, 405, 480 and 375); tests are 2.0 times the code. Section 7 now cuts the committed backend, unchanged, into 14 stacked PRs of 277 to 548 lines with exact file lists, each carrying the tests of its own code, and re-estimates the CLI (3 PRs, about 1430 lines with tests at 1.0 times the code) and the web (6 PRs, about 2520 lines with tests at 0.8). Superseded: units 1 to 14 in PRs 1 to 9. Folder error texts join `document-error.ts`, and the delete dialog reuses `ConfirmDialog`.
- 2026-12-13: Section 7 re-split to the 27 parts as pushed, with measured sizes. Backend sizes now measured per branch (B5 385, B6 433, B7 337, B8 519, B9 258, B10 369, B11 464, B12 547, B13 473); B5 also carries the two mapping log constants `toResponse` needs. CLI c01 to c03 measure 346, 547 and 488 (estimates were C1 to C3 at 500, 450 and 480); c03 also matches folder ids with case ignored. Web W1 to W6 became w01 to w09: the breadcrumb (w03), the detail folder path (w05) and rename (w07) are split out. Superseded: 23 PRs and the W5 and W6 exception. The picker hides, rather than disables, a moved folder's own subtree. New risk: the root hides filed documents between the w02 and w04 merges.
