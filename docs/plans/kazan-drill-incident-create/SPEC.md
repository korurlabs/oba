# Spec: Kazan drills and incidents get their own create and edit form

## 1. Summary

Feature `kazan-drill-incident-create`. A drill is a ticket of type DRILL and an incident a ticket of type INCIDENT, but the Drills and Incidents pages open the generic "Create Ticket" form: type FEATURE preselected, every ticket type pickable, and fields such as Mission Rank, Weight, Milestone and Vulnerability in view. After this change the Drills page has "Create Drill" and the Incidents page "Create Incident". Each opens the same ticket form shell in a fixed kind: the type is set and cannot be changed, the form shows the fields that matter for that kind, and the wording (title, submit, toasts, empty states) names the kind. An existing drill or incident opens in the same kind, with its type shown as a fixed chip. The generic form no longer offers DRILL or INCIDENT, and the server refuses a type change into or out of either. The drill type moves from its own dropdown into the filter panel.

Roles: board MEMBER and up create and edit (unchanged); guests keep the drills no-access state. Success: no path in the web app creates a drill or incident with another type or turns one into another type. Out of scope: board pages getting their own create-drill or create-incident action (A4), the CLI (it receives the new 422), alert-created incidents (unchanged).

## 2. User stories and acceptance criteria

```text
As a board member on the Drills page, I create a drill without seeing other ticket types.
- [ ] The toolbar button reads "Create Drill" (h-9, search row height); ⌥N and a kanban column "+" open the same form.
- [ ] The dialog title, tab title and submit read "Create Drill"; no Type select, a fixed "Drill" chip instead.
- [ ] Shown: Title, Description, Attachments, Board, Assignees, Reviewers, Drill section, Control, Due date, Priority.
- [ ] Sent fixed: type DRILL, status TODO (or the kanban column's), backlog placement, mission rank M, weight 1.
- [ ] Submit stays disabled until title, board and a complete drill section are set; success toast "Drill created".
As a board member on the Incidents page, I create an incident the same way.
- [ ] Button, title and submit read "Create Incident"; fixed "Incident" chip.
- [ ] Shown: Title, Description, Attachments, Board, Priority (P1, P2, P3; default P2), Playbook, Assignees.
- [ ] A P1 or P2 incident alerts the board as today; success toast "Incident created".
As a member opening an existing drill or incident (any page, board or link), I see its own form.
- [ ] Type is a read-only chip; the kind's edit fields show (4.6), plus any hidden field that holds a value.
- [ ] Moving an incident to Done still opens the close dialog (RCA, lessons learned).
As a member creating or editing any other ticket, I cannot pick DRILL or INCIDENT.
As an API or CLI caller, a type change into or out of DRILL or INCIDENT answers 422 KAZ_VAL_115 and changes nothing.
As a member on the Drills page, I narrow by drill type inside the filter panel.
- [ ] The "Drill type" category lists the three types as checkboxes, kept in the URL as `drillTypes`, counted in the badge, saved with the page filters.
- [ ] The standalone "All drill types" dropdown is gone.
- [ ] On the Incidents page the Priority category lists only P1, P2 and P3.
```

## 3. Code references

Frontend paths below `frontend/apps/kazan/`; backend below `backend/src/main/java/com/korur/oba/apps/kazan/`.

| Item | Kind | Where |
|---|---|---|
| Drills and Incidents pages render `AllTicketsView` | existing | `app/[locale]/(dashboard)/drills/page.tsx:36`; `.../incidents/page.tsx:33` |
| `AllTicketsView` empty states | existing | `features/all-tickets/components/all-tickets-view.tsx:58-75` |
| Toolbar: search, `DrillTypeFilterSelect`, filter panel, `AddTicketButton` | existing | `features/all-tickets/components/all-tickets-toolbar.tsx:60,66,91,110` |
| `PINNED_TICKET_TYPE`, drill type URL state, `filterPanelOptions`, `handleCreateTicket` | existing | `features/all-tickets/hooks/use-all-tickets-page.ts:54,152,326,374` |
| `useTicketDialogMachine` options, `openCreateTicketDialog`, ⌥N effect | existing | `hooks/use-ticket-dialog-machine.ts:26,84,130` |
| `OpenCreateTicketOptions`, `openCreateTicket` | existing | `features/tickets/hooks/use-ticket-navigation.ts:165,238` |
| `TICKET_ROUTE_PARAM`, `TicketCreateTarget`, `parseTicketRouteParams` | existing | `features/tickets/lib/ticket-route-params.ts:17,138,164` |
| `TicketModalHost` create key | existing | `features/tickets/components/ticket-modal-host.tsx:89` |
| `TicketCreateTargetForm`, `titleText`, create expand params | existing | `features/tickets/components/ticket-form.tsx:133,463,379` |
| Create page metadata | existing | `app/[locale]/(dashboard)/ticket/new/page.tsx:11` |
| `TicketFormFields`: `isIncident`, `typeField`, properties panel, drill section, submit label | existing | `features/tickets/components/ticket-form-fields.tsx:531,694,994,1023,1196` |
| `useTicketTypeOptions`, `usePriorityOptions` | existing | `features/tickets/components/ticket-form-options.tsx:22,99` |
| `useTicketForm` create defaults, type to priority effect, created and updated toasts | existing | `features/tickets/hooks/use-ticket-form.ts:744,979,1455,1816` |
| `useTicketCreateTarget` | existing | `features/tickets/hooks/use-ticket-create-target.ts:46` |
| `AddTicketButton` | existing | `components/ui/add-ticket-button.tsx:6` |
| `FilterCategory`, category list, type options | existing | `features/tickets/components/ticket-filter-panel.tsx:95,325,670` |
| `ticketFilterParams`; `countActiveTicketFilters` | existing | `features/tickets/hooks/use-ticket-filter-params.ts:13`; `lib/hooks/use-ticket-filters.ts:15` |
| `filterByDrillType`, `DrillTypeFilterSelect` | existing | `features/drills/lib/drill-type-filter.ts:15`; `features/drills/components/drill-type-filter-select.tsx:22` |
| `ticket-kind.ts`: kind, its type, its field profile | new | modelled on `features/tickets/lib/ticket-drill-form.ts` |
| `TicketType` enum | existing | `ticket/enums/TicketType.java:8` |
| `TicketServiceImpl.createTicket`, `updateTicket` (drill check at :369) | existing | `ticket/service/impl/TicketServiceImpl.java:161,339` |
| `TicketDrillValidator.ensureDrillDetailsMatchType` | existing | `ticket/validator/TicketDrillValidator.java:66` |
| `TicketLinkValidator.ensureIncidentPlaybookAllowed` (pattern) | existing | `ticket/validator/TicketLinkValidator.java:139` |
| `TicketValidator` (home of the new check) | existing | `ticket/validator/TicketValidator.java:37,205` |
| Last error code `VAL_CHAT_CHANNEL_NOT_VOICE` KAZ_VAL_114 | existing | `exception/ExceptionDomainKazanError.java:213` |
| `TicketController.updateTicket` 422 docs | existing | `ticket/controller/TicketController.java:209,214` |
| IT that turns a drill into FEATURE | existing | `backend/src/test/.../kazan/ticket/integration/TicketDrillIT.java:396` |
| CLI `--type` on update | existing | `cli/oba/cmd/apps/kazan/ticket/update.go:81` |

## 4. Technical design

### 4.1 Domain

Kazan tickets. A drill or incident stays a ticket on the shared endpoints (`POST`/`PUT` board tickets); no new endpoint. Shared vs separate: the generic form already carries the drill section and the incident playbook and priority scale, and `useTicketForm` (2100 lines) holds draft, expand, attachments and sub-tickets. So one form with a "ticket kind" profile, not separate DrillForm and IncidentForm components (which would duplicate that hook). The kind lives in one new module, `features/tickets/lib/ticket-kind.ts`.

### 4.2 Data model

No change. `tickets_drill_ck` (`V1_2_196__Kazan_Create_Runbooks_And_Ticket_Drills.sql:161`) already ties DRILL to its drill type, and the incident playbook to INCIDENT.

### 4.3 Migrations

Not applicable.

### 4.4 API contract

`PUT /kazan/boards/{boardId}/tickets/{ticketId}`: unchanged shape. New 422 `KAZ_VAL_115` (`VAL_TICKET_KIND_FIXED`, "A Drill or Incident ticket keeps its type, and no other ticket becomes one. Create a new drill or incident instead.") when the stored type and the sent type differ and either is DRILL or INCIDENT. The refusal carries only its code, no `errorValues`; the log line records both types. Create is unchanged: it already refuses a DRILL without drill details (KAZ_VAL_084) and drill details or a playbook on another type (KAZ_VAL_085, KAZ_VAL_096). Add the code to the controller's 422 description.

### 4.5 Service layer

```java
// TicketValidator, called in TicketServiceImpl.updateTicket before the drill checks
public void ensureTicketKindUnchanged(TicketType storedType, TicketType requestedType)
```

Null `requestedType`, or the same type, passes. Logs via `TicketExceptionLogConstant.TICKET_KIND_FIXED` and throws `ValidationException`, following `ensureIncidentPlaybookAllowed`. The deprecated TASK alias counts as FEATURE. `applyUpdatedDrill` and `applyUpdatedIncidentPlaybook` stay as they are.

### 4.6 Client

Kind module `ticket-kind.ts` (new):

```ts
export type TicketKind = "drill" | "incident";
export const TICKET_KIND_TYPE: Record<TicketKind, TicketType>;          // DRILL, INCIDENT
export function ticketKindOf(type: TicketType | undefined): TicketKind | null;
export type TicketFormFieldName = "status" | "placement" | "reviewers" | "labels" | "project" | ...;
export function ticketKindShowsField(kind: TicketKind | null, mode: "create" | "edit", field: TicketFormFieldName): boolean;
```

Field profile (not listed means hidden; generic tickets show everything as today):

| Kind | Create shows | Edit adds |
|---|---|---|
| drill | board, assignees, reviewers, drill section, control, dueDate, priority | status, placement, labels |
| incident | board, priority (P1 to P3), playbook, assignees | status, placement, reviewers, control, vulnerability, labels, dueDate |

In edit, a hidden field also shows when the ticket holds a value for it, so nothing stored is invisible. Hidden fields keep their default or loaded values and are sent as today.

Routing: `TICKET_ROUTE_PARAM.kind = "t_kind"`; `TicketCreateTarget.kind: TicketKind | null`, parsed with an allow-list; `OpenCreateTicketOptions.kind`; `ticketModalParams`, `CLEARED_MODAL_PARAMS`, the modal host create key, the create expand params and `useTicketCreateTarget` carry it. `useTicketDialogMachine({ kind })` passes it to `openCreateTicketDialog` and the ⌥N shortcut; `useAllTicketsPage` passes `drill` or `incident` by variant. Sub-ticket create never carries a kind.

Form: `TicketFormContent` takes `kind`; in edit the kind is `ticketKindOf(ticket.type)`. `useTicketForm` create defaults take `type: TICKET_KIND_TYPE[kind]` and, for an incident, priority P2. `TicketFormFields` gates each field with `ticketKindShowsField`; with a kind, `typeField` renders the `TicketTypeBadge` read-only in place of the select. Without a kind, `useTicketTypeOptions` leaves out DRILL and INCIDENT. Titles: create `ticket.kind.{drill|incident}.create`; submit the same text; `/ticket/new` metadata reads `t_kind`.

Pages: `AddTicketButton` gains an optional `label`; the toolbar passes `drills.create` or `incidentsPage.create`, default size (h-9, equal to `SenseySearchInput` sm). Toolbar order stays: search left; view toggle, columns, filter, create on the right. Empty states get a create action.

Drill type filter: `ticketFilterParams.drillTypes = parseAsArrayOf(parseAsStringEnum(TicketDrillType values))`; `FilterCategory` gains `drillType`, shown only when the panel gets `showDrillType` (Drills variant); `countActiveTicketFilters` counts it; `filterByDrillType` takes an array. `DrillTypeFilterSelect`, `DRILL_TYPE_PARAM` and `drillTypeParser` are deleted. The panel gets `priorityScale: "incident"` on the Incidents variant to list only P1 to P3. The Incidents toolbar has no standalone selector today, so nothing else moves.

Copy (en / nl / tr), new keys:

| Key | en | nl | tr |
|---|---|---|---|
| `drills.create` | Create Drill | Oefening aanmaken | Tatbikat Oluştur |
| `incidentsPage.create` | Create Incident | Incident aanmaken | Olay Oluştur |
| `ticket.kind.drill.create` | Create Drill | Oefening aanmaken | Tatbikat Oluştur |
| `ticket.kind.incident.create` | Create Incident | Incident aanmaken | Olay Oluştur |
| `kazan.tickets.messages.drillCreated` | Drill created | Oefening aangemaakt | Tatbikat oluşturuldu |
| `kazan.tickets.messages.incidentCreated` | Incident created | Incident aangemaakt | Olay oluşturuldu |
| `kazan.tickets.messages.drillUpdated` | Drill saved | Oefening opgeslagen | Tatbikat kaydedildi |
| `kazan.tickets.messages.incidentUpdated` | Incident saved | Incident opgeslagen | Olay kaydedildi |
| `drills.emptyDescription` (changed) | Create a drill to test a procedure, a response or the system, and it appears here. | Maak een oefening om een procedure, een respons of het systeem te testen, en ze verschijnt hier. | Bir prosedürü, bir müdahaleyi veya sistemi test etmek için bir tatbikat oluşturun, burada görünür. |
| `incidentsPage.emptyTitle` (changed) | No incidents yet | Nog geen incidenten | Henüz olay yok |
| `incidentsPage.emptyDescription` (changed) | Create an incident when something breaks in production, and it appears here. | Maak een incident aan als er in productie iets misgaat, en het verschijnt hier. | Üretimde bir şey bozulduğunda bir olay oluşturun, burada görünür. |
| `filters.drillType` | Drill type | Soort oefening | Tatbikat türü |

`drills.typeFilter.*` is removed. The form shows the server message of KAZ_VAL_115 as it shows other 422 messages. Warning toasts for failed attachments keep their ticket wording.

## 5. Access control

Unchanged: create and update need board MEMBER (`verifyBoardAccess`); the Drills page stays closed to guests (`DrillAccessGate`). KAZ_VAL_115 applies to every caller, agents included.

## 6. Integration points

Incident alerts (`isUrgentOpenIncident`), the incident close dialog and the drill evidence in compliance are untouched. The add-button height fix in the open `feat/sky-menu-width` work sets `AddTicketButton` to h-9; if it has not merged before PR 4, PR 4 sets the size itself.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | coding-engineer | backend | KAZ_VAL_115 check on update | `ExceptionDomainKazanError`, `TicketExceptionLogConstant`, `TicketValidator`, `TicketServiceImpl`, `TicketController` | none | 70 | 1 |
| 2 | full-stack-test-engineer | backend | validator unit tests; IT: DRILL to FEATURE and BUG to INCIDENT give 422 (rewrite `TicketDrillIT:396`) | `TicketValidatorUnitTest`, `TicketDrillIT`, `TicketServiceImplUnitTest` | 1 | (tests) | 1 |
| 3 | coding-engineer | frontend | kind module, `t_kind` routing, dialog machine option, type picker without DRILL and INCIDENT | `ticket-kind.ts`, `ticket-route-params.ts`, `use-ticket-navigation.ts`, `ticket-modal-host.tsx`, `use-ticket-create-target.ts`, `use-ticket-dialog-machine.ts`, `ticket-form-options.tsx` | none | 220 | 2 |
| 4 | coding-engineer | frontend | form in a kind: defaults, field gating, fixed type chip, titles, submit, toasts, create page metadata, locale keys of the form | `ticket-form.tsx`, `ticket-form-fields.tsx`, `use-ticket-form.ts`, `ticket/new/page.tsx`, `locales/*.json` | 3 | 330 | 3 |
| 5 | coding-engineer | frontend | pages: Create Drill and Create Incident buttons, empty states, drill type in the filter panel, incident priority scale, remove the dropdown | `all-tickets-toolbar.tsx`, `all-tickets-view.tsx`, `use-all-tickets-page.ts`, `add-ticket-button.tsx`, `ticket-filter-panel.tsx`, `use-ticket-filter-params.ts`, `use-ticket-filters.ts`, `drill-type-filter.ts`, `locales/*.json` | 3 | 260 | 4 |
| 6 | full-stack-test-engineer | frontend | tests of 4.6 / section 8 | test files beside the units | 3 to 5 | (tests) | 2 to 4 |

PR 1 is independent; PRs 2, 3, 4 stack in that order (PR 4 needs only PR 2, so it may go before PR 3).

## 8. Testing

Backend unit: `ensureTicketKindUnchanged` passes null, same type, FEATURE to BUG, TASK to FEATURE; refuses DRILL to FEATURE, FEATURE to DRILL, INCIDENT to BUG, BUG to INCIDENT, DRILL to INCIDENT. IT: the 422 leaves the stored ticket and drill unchanged.

Frontend (bun test): `ticketKindOf`; `ticketKindShowsField` for every kind, mode and field, and the stored-value rule; `parseTicketRouteParams` keeps `drill`, `incident`, drops other `t_kind`; `useTicketTypeOptions` lacks DRILL and INCIDENT; `filterByDrillType` with several types; `countActiveTicketFilters` counts `drillTypes`; drills toolbar has no dropdown and a "Create Drill" button.

Manual, as a MEMBER: create a procedure test and a P1 incident from their pages (dialog, ⌥N, kanban "+", expand to full page); open both from a board kanban and see the fixed chip; generic form offers neither type; drill type filter survives a refresh and a saved filter; as a GUEST the Drills page stays closed.

## 9. Non-functional requirements

The read-only type chip keeps the type's name for screen readers, as the badge in the select does. No new requests.

## 10. Open questions and risks

Assumptions to confirm:

- A1. The server refuses type changes into and out of DRILL and INCIDENT. Alternative: lock only in the web form; the CLI could still turn a drill into a feature, which silently deletes its drill details. Cost of A1: a BUG that turns out to be an incident cannot be reclassified; a new incident is created and linked.
- A2. The field sets in 4.6. Alternative: show every generic field under the kind's own title; less lean, nothing hidden.
- A3. Incident wording is "Create Incident", not "Declare incident"; the codebase has no "declare" wording.
- A4. Board pages keep only "Create Ticket"; a drill or incident is created from its own page. Alternative: a kind menu on the board's create button, a later change.
- A5. The old single `?drillType=` link value is dropped, not translated to `drillTypes`; links lose that one filter.
- A6. Priority keeps its label "Priority" on incidents (values P1 to P3), matching list columns and filters.

Risk: `TicketFormFields` and `useTicketForm` are large; PR 3 must not change generic ticket behaviour, which the existing form tests guard.

## Revisions

- 2026-12-20: the `KAZ_VAL_115` refusal carries only its code, no `errorValues`, following the errorValues convention; the log line before the throw records the stored and the sent type.
