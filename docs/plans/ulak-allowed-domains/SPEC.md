# Spec: Ulak allowed e-mail domains for an organization

## 1. Summary

Feature `ulak-allowed-domains`. Roles: OWNER and ADMIN set the rule; everyone who invites, accepts an invitation or changes a role is bound by it. An organization keeps a list of allowed e-mail domains (such as `korur.com`, `fepatex.nl`) and a guest policy. With at least one domain, a MEMBER, ADMIN or OWNER must have an address on one of them, and a GUEST follows the guest policy: `ANY_DOMAIN` (guests from anywhere), `ALLOWED_DOMAINS` (guests only from the list) or `NO_GUESTS`. Without domains the organization behaves exactly as today. Existing members are never removed or changed automatically.

Layer 1 (this spec, in full): the stored rule, its enforcement on every path into a membership or up a role (invitation create, invitation accept, role change, restore of a removed member), the settings card in the Ulak web app with a matching check in the invite dialog, and `oba ulak domains get|update` in the CLI. Success: an invitation, acceptance, restore or role raise that breaks the rule is refused with a clear error in the web app, the account app and the CLI. Later layers are in 4.7.

## 2. User stories and acceptance criteria

US-1 Set the rule. As an OWNER or ADMIN, I want to set allowed domains and a guest policy, so that only people from our companies join.
- [ ] Organization settings show a card "Member e-mail domains" with the domain list (add, remove) and the guest policy (three options); Save sends the whole rule.
- [ ] A domain is stored lower case without `@`; the form strips a leading `@` and lowercases before sending. An invalid domain, more than 20 domains or a duplicate is refused (422 `GEN_VAL_001`, 422 `ORG_VAL_007`).
- [ ] An empty list with a policy other than `ANY_DOMAIN` is refused (422 `ORG_VAL_008`); the form disables those two options while the list is empty.
- [ ] Saving does not touch existing members or pending invitations. A MEMBER or GUEST gets 403 on read and write, and the card is not shown to them.

US-2 Invite. As an ADMIN, I want an invitation outside the rule refused, so that nobody is invited by mistake.
- [ ] With domains set, an invitation as MEMBER or ADMIN for an address outside the list is refused (422 `ORG_VAL_004`).
- [ ] An invitation as GUEST is refused under `ALLOWED_DOMAINS` for an outside address (422 `ORG_VAL_005`) and always under `NO_GUESTS` (422 `ORG_VAL_006`).
- [ ] The invite dialog shows the allowed domains, hides GUEST under `NO_GUESTS`, and refuses the same addresses before sending, with the same rule as the server.

US-3 Accept. As an invited person, I am refused when the rule changed after I was invited, so that the rule holds at the moment I join.
- [ ] Accepting in the account app re-checks the invitation's role against the current rule and refuses with the same codes; the invitation stays PENDING and the account app shows the error toast.

US-4 Change role or restore. As an ADMIN, I cannot raise a person past what the rule allows.
- [ ] `PATCH .../members/{userId}/role` to a higher role is checked for the target role; a lower role is always allowed (taking access away is never blocked).
- [ ] `PATCH .../members/{userId}/restore` is checked for the role the membership comes back with.
- [ ] Re-enabling a DISABLED member and an agent's membership are not checked (see 10).

US-5 CLI. As an admin or an agent script, I want `oba ulak domains get` and `oba ulak domains update`, so that the rule is scriptable.
- [ ] `get` prints `DOMAINS` and `GUEST POLICY`; `--json` prints the API data.
- [ ] `update` reads one JSON object on stdin with `allowedDomains` and/or `guestPolicy`; only given keys change; unknown keys are refused before sending; nothing is sent when nothing changes.
- [ ] `oba ulak invite create` and `oba ulak member role` print the API's refusal unchanged.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `InvitationServiceImpl.createInvitation`, `acceptInvitation` | existing | `backend/src/main/java/com/korur/oba/shrine/invitation/service/impl/InvitationServiceImpl.java:79`, `:194` |
| `InvitationValidator` (ensure* style) | existing | `backend/.../shrine/invitation/validator/InvitationValidator.java:302` |
| `POST /invitations` (ADMIN) | existing | `backend/.../shrine/invitation/controller/InvitationController.java:64` |
| `POST /users/me/invitations/decision` | existing | `backend/.../shrine/identity/controller/UserProfileController.java:151` |
| `OrganizationMemberServiceImpl.changeMemberRole`, `restoreMember`, `updateMemberStatus` | existing | `backend/.../shrine/organization/service/impl/OrganizationMemberServiceImpl.java:258`, `:126`, `:173` |
| `PATCH .../members/{userId}/role`, `/restore` | existing | `backend/.../shrine/organization/controller/OrganizationMemberController.java:203`, `:290` |
| `Organization` entity | existing | `backend/.../shrine/organization/entity/Organization.java:41` |
| `OrganizationMemberRole.isAtLeast` | existing | `backend/.../shrine/organization/enums/OrganizationMemberRole.java:110` |
| `ExceptionDomainOrganizationError` (ORG_VAL_002, 003 used) | existing | `backend/.../shrine/organization/exception/ExceptionDomainOrganizationError.java:23` |
| Agent membership (exempt) | existing | `backend/.../shrine/agent/service/impl/AgentServiceImpl.java:126` |
| Model for a settings endpoint (GET MEMBER, PUT ADMIN) | existing | `backend/.../shrine/keysequence/controller/KeySequenceController.java:60`, `:135` |
| Model for an org child entity with `organization_id` column | existing | `backend/.../shrine/legalentity/entity/LegalEntity.java:47`, migration `V1_2_129__Shrine_Create_Legal_Entities.sql` |
| Latest migration on main | existing | `backend/src/main/resources/db/migration/V1_2_241__Kazan_Create_Ticket_Expirations.sql` |
| Ulak settings section render | existing | `frontend/apps/ulak/features/organizations/components/current-organization-page.tsx:263` |
| Section prefetch | existing | `frontend/apps/ulak/app/[locale]/(dashboard)/_lib/prefetch-current-organization.ts:68` |
| Invite dialog | existing | `frontend/apps/ulak/features/organizations/components/create-organization-invitation-dialog.tsx:35` |
| API routes, query keys, org API | existing | `frontend/apps/ulak/lib/api-routes.ts:3`, `features/organizations/hooks/query-keys.ts:17`, `features/organizations/api/index.ts:29` |
| Account app accept error toast | existing | `frontend/apps/account/features/pending-invitations/hooks/use-pending-invitations.ts:56` |
| CLI settings command (stdin JSON model) | existing | `cli/oba/cmd/apps/ulak/settings/settings.go:57`, `cli/oba/internal/apps/ulak/settings/update.go:30` |
| CLI client model | existing | `cli/oba/internal/dojo/client/keysequence.go:33` |
| CLI ulak root | existing | `cli/oba/cmd/apps/ulak/ulak.go:23` |
| `OrganizationEmailDomain`, `OrganizationGuestEmailPolicy`, repository | new | modelled on `LegalEntity`, `OrganizationStatus` |
| `OrganizationEmailPolicyController`, service, query service, validator, request, response | new | in `shrine/organization/*`, modelled on `KeySequenceController` and `OrganizationValidator` |
| `organization-email-policy-card.tsx`, `use-email-policy.ts`, `lib/email-policy.ts` | new | modelled on `organization-detail-form.tsx`, `use-invitations.ts` |
| `cli/oba/cmd/apps/ulak/domains/`, `cli/oba/internal/apps/ulak/domains/`, `internal/dojo/client/emailpolicy.go` | new | modelled on the `settings` packages and `keysequence.go` |

Home: the rule lives in the `organization` domain, not a new `shrine/emaildomain` package like `keysequence`, because `OrganizationMemberServiceImpl` enforces it inside the same domain and `InvitationServiceImpl` already calls a validator of another domain (`AgentValidator`).

## 4. Technical design

### 4.1 Domain

`shrine/organization`. Used by `shrine/invitation` (create, accept) through `OrganizationEmailPolicyValidator`. Audit through `AuditService`, as `OrganizationServiceImpl.updateOrganizationStatus` does. The rule: domains empty means allowed; otherwise the address's domain (text after the last `@`, lower case with `Locale.ROOT`) must equal a listed domain exactly (no subdomain match) for MEMBER and up; a GUEST is allowed under `ANY_DOMAIN`, needs a listed domain under `ALLOWED_DOMAINS`, and is refused under `NO_GUESTS`.

### 4.2 Data model

- `OrganizationGuestEmailPolicy` enum: `ANY_DOMAIN`, `ALLOWED_DOMAINS`, `NO_GUESTS`.
- `Organization`: new `guestEmailPolicy` (`@Builder.Default ANY_DOMAIN`, `PostgreSQLEnumJdbcType`, not null).
- `OrganizationEmailDomain extends BaseEntity`: `organizationId UUID` (not null, not updatable), `domain String` (253, not null).

### 4.3 Migrations

`V1_2_242__Shrine_Create_Organization_Email_Domains.sql` (renumber if another branch takes 242 first):
- type `shrine_organization_guest_email_policy_enum` (`ANY_DOMAIN`, `ALLOWED_DOMAINS`, `NO_GUESTS`);
- `shrine.organizations` add `guest_email_policy` of that type, `NOT NULL DEFAULT 'ANY_DOMAIN'`;
- table `shrine.organization_email_domains`: `id UUID` pk default `gen_random_uuid()`, `organization_id UUID NOT NULL` fk to `shrine.organizations(id) ON DELETE CASCADE`, `domain VARCHAR(253) NOT NULL`, `created_at`, `updated_at` as in legal_entities; `organization_email_domains_organization_id_domain_uk UNIQUE (organization_id, domain)` (also serves lookups); check `organization_email_domains_domain_lower_ck (domain = lower(domain))`.

### 4.4 API contract

`GET /organizations/{organizationId}/email-policy` (ADMIN) and `PUT` same path (ADMIN, full replacement). Both answer:

```java
record OrganizationEmailPolicyResponse(List<String> allowedDomains, OrganizationGuestEmailPolicy guestPolicy)
record OrganizationEmailPolicyUpdateRequest(
    @NotNull @Size(max = 20) List<@NotNull @Pattern(regexp = OrganizationConstant.EMAIL_DOMAIN_PATTERN) String> allowedDomains,
    @NotNull OrganizationGuestEmailPolicy guestPolicy)
```

`allowedDomains` sorted alphabetically. `EMAIL_DOMAIN_PATTERN`: lower-case labels of 1 to 63 letters, digits or inner hyphens, at least two labels, total at most 253. Errors: 400 malformed body; 403 below ADMIN (`ORG_SEC_003`); 422 `GEN_VAL_001` (pattern, size, null), `ORG_VAL_007` duplicate domain, `ORG_VAL_008` restricted policy with no domain.

New error codes in `ExceptionDomainOrganizationError` (category VAL, 422), without `errorValues` (the client knows the address it sent): `ORG_VAL_004` "Members of this organization need an e-mail address on one of its allowed domains.", `ORG_VAL_005` "Guests of this organization need an e-mail address on one of its allowed domains.", `ORG_VAL_006` "This organization does not accept guests.", `ORG_VAL_007` "A domain is listed more than once.", `ORG_VAL_008` "Choose at least one allowed domain before restricting guests." Existing endpoints that gain these codes: `POST /invitations`, `POST /users/me/invitations/decision`, `PATCH .../members/{userId}/role`, `PATCH .../members/{userId}/restore` (add to their `@ApiResponses`).

### 4.5 Service layer

```java
OrganizationEmailPolicyResponse OrganizationEmailPolicyQueryService.getPolicy(UUID organizationId);
OrganizationEmailPolicyResponse OrganizationEmailPolicyService.updatePolicy(User actor, UUID organizationId, OrganizationEmailPolicyUpdateRequest request);
void OrganizationEmailPolicyValidator.ensureEmailAllowedForRole(UUID organizationId, String email, OrganizationMemberRole role);
```

- `updatePolicy` (`@Transactional`): refuse duplicates and restricted-without-domains; delete the rows not in the list, insert the new ones, set `guestEmailPolicy`; audit `EMAIL_POLICY_UPDATED` with old and new values; log start and end. Mapper method `toEmailPolicyResponse` in `OrganizationMapper`.
- `ensureEmailAllowedForRole` reads the organization and its domains, applies 4.1 and throws `ValidationException` with `ORG_VAL_004/005/006`; logs at info without the full address (domain only).
- `InvitationServiceImpl.createInvitation`: call after `ensureRoleNotOwner` with `request.email()`, `request.role()`.
- `acceptInvitation` path: call in `processDecision` before `acceptInvitation`, only for `ACCEPT`, with `invitation.getEmail()` and `invitation.getRole()`, so the refusal leaves the invitation PENDING.
- `changeMemberRole`: when the new role is higher (`!member.getRole().isAtLeast(request.role())`), call with `member.getUser().getEmail()` and `request.role()`.
- `restoreMember`: call with the deleted member's user e-mail and stored role before `restoreMemberWithoutGithubLogin`. Not called from the invitation re-accept path (already checked).

### 4.6 Client

Ulak web (`frontend/apps/ulak`):
- `lib/api-routes.ts`: `organizations.emailPolicy(id)`. `features/organizations/api/index.ts`: `getEmailPolicy`, `updateEmailPolicy`. `hooks/query-keys.ts`: `EMAIL_POLICY_KEYS.detail(orgId)`.
- `hooks/use-email-policy.ts` (new): `useEmailPolicy`, `useUpdateEmailPolicy` (toast success; error toast with `error.message`; invalidates `EMAIL_POLICY_KEYS.detail`).
- `schemas/index.ts`: response schema and form schema (domain regex equal to the server's, max 20, unique, empty list only with `ANY_DOMAIN`).
- `lib/email-policy.ts` (new): `normalizeDomain`, `isEmailAllowedForRole(email, role, policy)`, mirroring 4.1.
- `components/organization-email-policy-card.tsx` (new): rendered under `OrganizationDetailForm` in the `settings` case only when `canEdit`; domain chips with an add field, guest policy select, Save disabled until dirty and valid.
- `create-organization-invitation-dialog.tsx`: reads the policy, shows the allowed domains, drops GUEST from the options under `NO_GUESTS` with domains, and adds a `superRefine` with `isEmailAllowedForRole`.
- Prefetch: `emailPolicy` query added to the `settings` and `invitations` cases of `sectionQueries`.
- Text in `locales/en.json`, `nl.json`, `tr.json` under `organization.emailPolicy.*`.
- Account app: no change; the decision toast already shows the server message.

CLI (`cli/oba`): `internal/dojo/client/emailpolicy.go` (`EmailPolicy`, `GetEmailPolicy`, `UpdateEmailPolicy`); `internal/apps/ulak/domains` (`Get`, `Update` laying given keys over the current rule, `Print`); `cmd/apps/ulak/domains/domains.go` with help in the style of `settings.go`; register in `ulak.go`; one line in `invite create` help naming `oba ulak domains get`.

### 4.7 Later layers

- DNS ownership verification: a TXT token per domain, `verified_at` on `organization_email_domains`, only verified domains count.
- Report of existing members and pending invitations outside the rule, with a bulk revoke of such invitations.
- Check on re-enable of a disabled member, and on a user's e-mail change from Keycloak.
- Subdomain matching option (`*.korur.com`).

## 5. Access control

| Operation | Roles | Backend | Clients |
|---|---|---|---|
| Read rule | OWNER, ADMIN | `@RequiredUserAccess(ADMIN)`, path id must equal `X-Organization-ID` | card and dialog only for `canEdit`; CLI shows API 403 |
| Update rule | OWNER, ADMIN | `@RequiredUserAccess(ADMIN)` | same |
| Enforcement | everyone | validator in services; no bypass for OWNER | dialog pre-check; server is the authority |

Tenant separation: every query filters on the path organization id; `organization_email_domains` rows carry `organization_id`.

## 6. Integration points

Invitation and organization member services; account app decision flow (unchanged code); audit log; agents exempt by construction (they never pass through these paths). No external service.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | database-migration-engineer | schema | Migration 242 | `db/migration/V1_2_242__...sql` | - | 45 | 1 |
| 2 | coding-engineer | backend | Enum, entity, `Organization` field, repository, request, response, mapper method, error codes 007/008, constants | `shrine/organization/*` | 1 | 230 | 1 |
| 3 | coding-engineer | backend | Query service, service, controller, audit | `shrine/organization/{service,controller}` | 2 | 250 | 1 |
| 4 | full-stack-test-engineer | backend | Tests for 2-3 | `src/test/.../organization` | 3 | 0 | 1 |
| 5 | coding-engineer | backend | Validator, codes 004-006, calls in invitation create/accept, role change, restore, `@ApiResponses` | `organization/validator`, `InvitationServiceImpl`, `OrganizationMemberServiceImpl`, controllers | 3 | 170 | 2 |
| 6 | full-stack-test-engineer | backend | Tests for 5 | `src/test/...` | 5 | 0 | 2 |
| 7 | coding-engineer | web | Routes, API, keys, hooks, schemas, lib, card, page, prefetch, dialog, locales | `frontend/apps/ulak/...` | 3 | 520 | 3 |
| 8 | full-stack-test-engineer | web | Tests for 7 | `*.test.ts(x)` | 7 | 0 | 3 |
| 9 | coding-engineer | cli | Client, internal package, command, registration | `cli/oba/...` | 3 | 330 | 4 |
| 10 | full-stack-test-engineer | cli | Go tests for 9 | `*_test.go` | 9 | 0 | 4 |

PRs (merge order, stacked): PR 1 schema and rule endpoint (~525), PR 2 enforcement (~170, on PR 1), PR 3 web (~520, on PR 1; merge after PR 2), PR 4 CLI (~330, on PR 1). Units 7 and 9 can run in parallel with 5. This spec (about 200 counted lines) ships in PR 2, which keeps every PR under 600.

## 8. Testing

Backend unit: validator matrix (no domains; MEMBER/ADMIN/OWNER inside and outside; GUEST under each policy; upper-case address; address with two `@`); `updatePolicy` replace, duplicates, restricted-without-domains, audit. Integration (Postgres): PUT then GET round trip; 403 for MEMBER; invitation create refused per code; accept refused after the rule tightened, invitation still PENDING; role raise refused, demotion allowed; restore refused; organization without domains unchanged on every path.
Web: `isEmailAllowedForRole` and form schema cases equal to the backend matrix; card renders, disables restricted options on empty list, sends normalized domains; dialog hides GUEST under `NO_GUESTS` and shows the field error.
CLI: `Update` merge, unknown key, nothing-to-send, print table, stdin terminal refusal.
Manual: OWNER sets `korur.com, fepatex.nl` with `ALLOWED_DOMAINS`; invite `x@gmail.com` as GUEST (refused), `y@fepatex.nl` as MEMBER (sent); tighten to `NO_GUESTS`, accept an older guest invitation in the account app (refused toast); `oba ulak domains update` and `oba ulak member role` as ADMIN.

## 9. Non-functional requirements

Security: the rule is enforced server side on every path; the client check is convenience only. Logs carry the domain, never the full address. Performance: one indexed read per enforcement call. Accessibility: chips removable by keyboard, errors announced by the form fields.

## 10. Open questions and risks

Assumptions to confirm:
1. Storage: a child table plus a column on `organizations`. Alternative `TEXT[]` column is fewer lines but leaves no place for per-domain verification later.
2. Separate `/email-policy` endpoint, not fields on `PUT /organizations/{id}`: that update is a full replacement used by the account app and `oba ulak org update`, which would clear the rule.
3. Exact domain match; subdomains not included. Alternative: `korur.com` would admit `x@eu.korur.com`.
4. An empty list forces `ANY_DOMAIN`, so "no guests at all" needs at least one domain. Alternative: allow `NO_GUESTS` alone, which changes "without domains behaves as today".
5. A role lowering is never checked. Alternative: also check it, which could block demoting an outside admin to guest under `NO_GUESTS`.
6. Restore is checked; re-enabling a disabled member is not (a disabled member is still a member). Alternative: check both.
7. ADMIN may change the rule, not only OWNER, per the brief. Alternative: OWNER only, `@RequiredUserAccess(OWNER)`.
8. CLI command `oba ulak domains get|update`. Alternatives: `oba ulak org domains` or extending `oba ulak settings` (today only key prefixes).
9. Web placement: a card on the Organization settings tab. Alternative: a third settings tab "Members" at `/settings/members`.

Risks: migration number 242 may be taken by a parallel branch (renumber before merge). Pending invitations made before a tighter rule stay listed until accepted or revoked (layer 2 report).

## Revisions

None.
