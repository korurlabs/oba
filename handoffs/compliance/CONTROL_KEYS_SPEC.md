# Control keys: KCTL-N

Status: draft for review · Part of phase 1 of [SPEC.md](SPEC.md) · 2026-12-05

## 1. Why

Today the key of a control is plain text at the start of its name: `DA-07 No immutable backups`.

- **Not stable.** The prefix repeats the category. A control that moves to another category either keeps a wrong key or gets a new one, which breaks every reference to it.
- **Not enforced.** Nothing stops two controls from both being called `DA-07 …`, and nothing stops a name without a key.
- **Phase 2 needs a handle.** ISO 27001, NIS2 and SOC 2 requirements, evidence, Kalkan pages and the risk register will all point at controls. They need a key that never changes.

We follow Drata (`DCF-1`, `DCF-2` …) and our own vulnerabilities (`KVE-15`): one flat number per organization, handed out once and never reused, with a prefix the organization sets in Ulak.

## 2. What changes

| | Before | After |
|---|---|---|
| Key | text inside the name, `DA-07` | own field `key`, `KCTL-23` |
| Name | `DA-07 No immutable backups` | `No immutable backups` |
| Category | `DATA` | `DATA` (unchanged, still filter and group by it) |
| Prefix | hard-coded per domain | per organization, set in **Ulak → Kazan settings**, default `KCTL` |

Rules, the same as for KVE:

- The key is `<prefix>-<number>`, the number with at least two digits, as vulnerability keys are (`KVE-07`): `KCTL-01`, `KCTL-88`, `KCTL-100`.
- Oba hands out the key on create. It can't be typed in or edited.
- A number is never reused, also not after a delete. The counter only goes up.
- A prefix change applies to new controls only. Existing keys keep the prefix they were created with, and the counter keeps counting across prefixes.
- Prefix shape: 2 to 10 characters, capitals and digits, starting with a letter (`^[A-Z][A-Z0-9]{1,9}$`), the same as KVE.

**Why `KCTL` as the default:** it reads as "Korur control", just as `KVE` is oba's default for vulnerabilities in every organization. The migration hands out keys to the existing controls with the default prefix, before anyone can set one in Ulak, so the default is what Korur's 88 controls keep. Another organization can set its own prefix before it creates controls.

## 3. Backend (this PR)

### 3.1 Data

New table `kazan.compliance_settings`, one row per organization. It is named for the whole Compliance area so phase 2 can add the asset prefixes (`BM`, `BW`) to the same row.

| Column | Type | Note |
|---|---|---|
| organization_id | UUID, PK, FK organizations ON DELETE CASCADE | |
| control_key_prefix | VARCHAR(10), default `KCTL` | check `^[A-Z][A-Z0-9]{1,9}$` |
| control_key_counter | INTEGER, default 0 | last number handed out, check `>= 0` |
| created_by, created_at, updated_by, updated_at | | as in `vulnerability_settings` |

No row reads as prefix `KCTL` and counter 0. The row is created on the first prefix save or the first control.

`kazan.compliance_controls` gets two columns:

| Column | Type | Constraint |
|---|---|---|
| number | INTEGER NOT NULL | unique (organization_id, number) |
| key | VARCHAR(32) NOT NULL | unique (organization_id, key) |

### 3.2 Migration `V1_2_160__Kazan_Add_Compliance_Control_Keys.sql`

One migration, in this order:

1. Create `compliance_settings`.
2. Add `number` and `key` as nullable.
3. Number the controls of each organization 1 to N, ordered by `sort_order`, then `created_at`, then `id`. Key = `KCTL-` + number (the default prefix).
4. Strip a leading code from the name: `^[A-Z]{2,3}-[0-9]{2} +`. A name without a code keeps its name.
5. Replace old codes in `description` and `expected` with the new keys, within the same organization (whole-word match, so `DA-07` never touches `DA-070`). Each text is scanned once from left to right, so a written key is never replaced again. A code that two controls of one organization shared is left as it is (none does in production). Today 6 controls refer to others this way: KCTL-03, KCTL-11, KCTL-15, KCTL-18, KCTL-24 and KCTL-31.
6. Insert a `compliance_settings` row per organization that has controls, with counter = its highest number.
7. Set `number` and `key` to NOT NULL and add the unique keys.

Checked against production on 2026-12-05: all 88 names start with a code, no code appears twice, and the names stay unique after stripping, so the existing unique name constraint holds.

### 3.3 API

| Method | Path | Change |
|---|---|---|
| GET | `/kazan/compliance/controls` | each control gets `key` and `number`; new optional `key` filter (exact, case ignored) and `search` (key or name, partial, case ignored); the list keeps its order (category, sort order, name) |
| POST | `/kazan/compliance/controls` | hands out the next key; the request has no key field |
| PUT | `/kazan/compliance/controls/{id}`, `/{id}/outcome`, `/{id}/status` | key unchanged; the requests have no key field |
| GET | `/kazan/compliance/settings` | **new**, `{ controlKeyPrefix }`, members |
| PUT | `/kazan/compliance/settings` | **new**, sets the prefix, organization admins only |
| GET | `/kazan/vulnerabilities` | new optional `key` filter (exact, case ignored), beside the existing `search` |
| GET | `/kazan/vulnerabilities/by-key/{key}` | **removed**; the CLI reads a key through `?key=` instead |

Key allocation works as for KVE: the counter stays in the settings row for both (`compliance_settings.control_key_counter`, `vulnerability_settings.key_counter`), and an atomic upsert raises it and holds the settings row lock until the transaction ends, so two creates at the same moment never get the same number. The number is taken after the name check, so a create refused for a taken name hands out no number.

The settings code sits beside the control and score code in the layers of `apps/kazan/compliance` (`ComplianceSetting`, `ComplianceSettingRepository`, `ComplianceSettingService`, `ComplianceSettingController` …), as `VulnerabilitySetting` does in `apps/kazan/vulnerability`.

Controls and vulnerabilities look up by key the same way: through the query request of the list, as every other filter does. There are no by-key endpoints; the vulnerability one is removed in this PR, and the CLI's `vulnerability get` and `update` read the key through the list instead (an empty list exits 2 with the same `KAZ_NOT_021` error the 404 gave).

| Filter | Matches | Use |
|---|---|---|
| `key` | the key, exact, case ignored (stripped and upper-cased) | a lookup: at most one result, an empty list when the organization has no such key. `KCTL-20` never finds `KCTL-200`, and `KCTL-2` finds nothing because keys are stored padded |
| `search` | the key or the name (title for vulnerabilities), partial, case ignored, LIKE wildcards taken literally | a search box: `KCTL-2` finds `KCTL-20` … `KCTL-29` and `KCTL-200` |

Both exist because `search` cannot serve a lookup: it is partial, so a short key also finds the longer ones, and the vulnerability list is paginated, so the one wanted may not even be on the first page. The filters combine with AND, also with `status` (and with `statuses` and `severities` for vulnerabilities). Both lists run as a JPA Specification (organization, then each filter); the control list stays unpaginated, in the same order.

Error codes: a bad prefix returns a validation error with the same message style as the KVE prefix. Both new settings handlers join `RequiredUserAccessMatrixIT`.

### 3.4 Tests

- The migration on a scratch database (`ComplianceControlKeyMigrationIT`): 88 controls with the production code families in sort order (keys such as DA-07 → KCTL-51, stripped names, counter 88), the numbering order, the name and reference rules, and the constraints afterwards.
- Create hands out `KCTL-89`, then a delete and a create hand out `KCTL-90`, not `KCTL-89` again.
- A prefix change: new controls get the new prefix, old ones keep theirs.
- Concurrent creates get distinct numbers.
- For controls and vulnerabilities alike: the `key` filter is exact (`KCTL-20` does not find `KCTL-200`, `KVE-07` does not find `KVE-070`), ignores case, combines with `status` and `search`, and answers an empty list for a key of another organization.
- `search` finds a full key, a partial key (`KCTL-2` finds `KCTL-20` …) and part of a name, ignores case, takes `%` and `_` literally, combines with `status`, and never lists another organization's controls.

## 4. Later PRs

| PR | Scope |
|---|---|
| Web app (Kazan) | Key column and search by key in the controls list; key on the card and the dialog; the name field no longer suggests a code |
| Web app (Ulak) | "Control key prefix" field next to the vulnerability key prefix in Kazan settings |
| CLI | `KEY` column in `control list`; `control get KCTL-23`; `oba kazan compliance settings get / set --control-key-prefix` |

Each needs the backend PR merged first. Until the web app PR lands, the list shows names without codes and without keys, so the web app PR should follow straight after.

## 5. Out of scope

- A legacy field for the old `DA-07` codes. The table below is the one-time record of the old codes; there is no deprecation field.
- Changing references to old codes outside oba: Kalkan pages, the KVE-15 description, the risk register and old pull requests. These are updated by hand once, using the table below.
- Requirements, mappings and the other phase 2 entities.

## 6. Old codes and new keys (production, 2026-12-05)

Numbered in `sort_order`, as step 3 of the migration does.

| New key | Old code | Name after the migration | Category |
|---|---|---|---|
| KCTL-01 | ID-01 | MFA enforced by security defaults, not phishing-resistant | IDENTITY |
| KCTL-02 | ID-02 | Shared accounts hold administrator rights | IDENTITY |
| KCTL-03 | ID-03 | Shared mailbox accounts blocked from sign-in | IDENTITY |
| KCTL-04 | ID-04 | Long-lived app secrets and user consent | IDENTITY |
| KCTL-05 | ID-05 | Offboarding does not cover Entra ID | IDENTITY |
| KCTL-06 | ID-06 | Standing admin roles and overdue access review | IDENTITY |
| KCTL-07 | ID-07 | Keycloak admin console exposed to the internet | IDENTITY |
| KCTL-08 | ID-08 | Fepatex staff realm accepts short passwords | IDENTITY |
| KCTL-09 | ID-09 | MFA is not enforced in Keycloak | IDENTITY |
| KCTL-10 | ID-10 | Client settings and long-lived sessions | IDENTITY |
| KCTL-11 | ID-11 | GitHub shared owner account and Terraform gaps | IDENTITY |
| KCTL-12 | NE-01 | Cloudflare address list is updated by hand | NETWORK_EDGE |
| KCTL-13 | NE-02 | Every zone enforces TLS 1.2 and HSTS | NETWORK_EDGE |
| KCTL-14 | NE-03 | WAF and rate limiting cannot be proven | NETWORK_EDGE |
| KCTL-15 | NE-04 | Cloudflare Access does not require MFA | NETWORK_EDGE |
| KCTL-16 | NE-05 | Old tunnels and forgotten DNS records | NETWORK_EDGE |
| KCTL-17 | NE-06 | Database reachable only privately and encrypted | NETWORK_EDGE |
| KCTL-18 | NE-07 | Key Vaults and storage open to internet | NETWORK_EDGE |
| KCTL-19 | NE-08 | Pods can reach the internet freely | NETWORK_EDGE |
| KCTL-20 | NE-09 | DKIM signing off, korur.io incomplete | NETWORK_EDGE |
| KCTL-21 | NE-10 | Registrar security unproven, DNSSEC incomplete | NETWORK_EDGE |
| KCTL-22 | NE-11 | Email protections and sending permissions are weak | NETWORK_EDGE |
| KCTL-23 | CP-01 | Defender for Cloud and Azure Policy off | CLOUD_PLATFORM |
| KCTL-24 | CP-02 | AKS API server open to the internet | CLOUD_PLATFORM |
| KCTL-25 | CP-03 | Orphaned and dangling cluster role bindings | CLOUD_PLATFORM |
| KCTL-26 | CP-04 | Pod security and network policies missing | CLOUD_PLATFORM |
| KCTL-27 | CP-05 | ArgoCD projects and roles are too broad | CLOUD_PLATFORM |
| KCTL-28 | CP-06 | Platform secrets sit in plain Kubernetes Secrets | CLOUD_PLATFORM |
| KCTL-29 | CP-07 | Open registry with orphaned role assignments | CLOUD_PLATFORM |
| KCTL-30 | CP-08 | Images are mutable and patched late | CLOUD_PLATFORM |
| KCTL-31 | CP-09 | Production vault readable by the node identity, no RBAC | CLOUD_PLATFORM |
| KCTL-32 | CP-10 | Terraform state holds the old database password | CLOUD_PLATFORM |
| KCTL-33 | CP-11 | Remaining permission gaps in the Terraform pipeline | CLOUD_PLATFORM |
| KCTL-34 | CP-12 | No KEK backup outside the vault | CLOUD_PLATFORM |
| KCTL-35 | CP-13 | Encryption relies only on the platform key | CLOUD_PLATFORM |
| KCTL-36 | AP-01 | Security headers missing on web applications | APPLICATIONS |
| KCTL-37 | AP-02 | Session cookies reach every korur.com subdomain | APPLICATIONS |
| KCTL-38 | AP-03 | APIs require sign-in and hide error details | APPLICATIONS |
| KCTL-39 | AP-04 | Yurt lacks enforced authorisation and rate limiting | APPLICATIONS |
| KCTL-40 | AP-05 | Oba API documentation open without sign-in | APPLICATIONS |
| KCTL-41 | AP-06 | Kalseer does not check the token audience | APPLICATIONS |
| KCTL-42 | AP-07 | No penetration test evidence, fragmented threat model | APPLICATIONS |
| KCTL-43 | AP-08 | CLI, devstack and operator releases are unsigned | APPLICATIONS |
| KCTL-44 | AP-09 | Clients store credentials securely | APPLICATIONS |
| KCTL-45 | DA-01 | Customer attachments are publicly readable | DATA |
| KCTL-46 | DA-02 | Applications use the storage account key | DATA |
| KCTL-47 | DA-03 | Blob retention and container inventory incomplete | DATA |
| KCTL-48 | DA-04 | MinIO and Outline removed, Outline database kept | DATA |
| KCTL-49 | DA-05 | Shared database admin account used by applications | DATA |
| KCTL-50 | DA-06 | Backups short-lived, single-region and untested | DATA |
| KCTL-51 | DA-07 | No immutable backup separate from production | DATA |
| KCTL-52 | DA-08 | No high availability, continuity untested | DATA |
| KCTL-53 | DA-09 | Microsoft 365 sharing closed, Teams open to every tenant | DATA |
| KCTL-54 | DV-01 | Devices are not centrally managed | DEVICES |
| KCTL-55 | DV-02 | Disk encryption unproven, missing on one laptop | DEVICES |
| KCTL-56 | DV-03 | No endpoint protection (EDR) | DEVICES |
| KCTL-57 | DV-04 | Updates, screen lock and scan scripts unverified | DEVICES |
| KCTL-58 | DV-05 | Lost device response unworkable and untested | DEVICES |
| KCTL-59 | DV-06 | No travel or network security rules | DEVICES |
| KCTL-60 | DV-07 | AI agent runs production commands without asking | DEVICES |
| KCTL-61 | DV-08 | Agents are not centrally limited or monitored | DEVICES |
| KCTL-62 | DS-01 | No CODEOWNERS, gaps in code scanning and required CI | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-63 | DS-02 | Secret scanning gaps in private repositories | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-64 | DS-03 | CI secrets and permissions wider than needed | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-65 | DS-04 | CI actions not pinned to commit SHAs | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-66 | DS-05 | Village images unscanned at build and unsigned | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-67 | DS-06 | Dependency vulnerabilities fixed late, without targets | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-68 | DS-07 | Kalseer CLI and API on unsupported versions | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-69 | DS-08 | Empty catch ban only partly enforced | DEVELOPMENT_SUPPLY_CHAIN |
| KCTL-70 | DR-01 | Azure audit logs kept outside the cluster, Kubernetes reads not logged | DETECTION_RESPONSE |
| KCTL-71 | DR-02 | Logs are short-lived and only in-cluster | DETECTION_RESPONSE |
| KCTL-72 | DR-03 | Keycloak sign-in and admin events not recorded | DETECTION_RESPONSE |
| KCTL-73 | DR-04 | Detection rules for security events are missing | DETECTION_RESPONSE |
| KCTL-74 | DR-05 | Kalseer access logs incomplete and alterable | DETECTION_RESPONSE |
| KCTL-75 | DR-06 | Bulk secret reads unalerted, KEK access alerted | DETECTION_RESPONSE |
| KCTL-76 | DR-07 | Operator sign-ins and role changes not monitored | DETECTION_RESPONSE |
| KCTL-77 | DR-08 | Availability and processing failure alerts incomplete | DETECTION_RESPONSE |
| KCTL-78 | DR-09 | Oba and customer application security events not monitored | DETECTION_RESPONSE |
| KCTL-79 | DR-10 | Alert chain depends on one cluster | DETECTION_RESPONSE |
| KCTL-80 | DR-11 | Cloud and SaaS security alerts not routed | DETECTION_RESPONSE |
| KCTL-81 | DR-12 | Incident procedure exists, its practice unproven | DETECTION_RESPONSE |
| KCTL-82 | CO-01 | Policies outdated and contradicting actual practice | COMPLIANCE |
| KCTL-83 | CO-02 | Management review incomplete, no internal audit recorded | COMPLIANCE |
| KCTL-84 | CO-03 | Scope, risk register and SoA are inaccurate | COMPLIANCE |
| KCTL-85 | CO-04 | Running systems missing from the asset inventory | COMPLIANCE |
| KCTL-86 | CO-05 | Personal data inventory and agreements not evidenced | COMPLIANCE |
| KCTL-87 | CO-06 | Stripe and Apple missing from supplier register | COMPLIANCE |
| KCTL-88 | CO-07 | Training and onboarding controls not evidenced | COMPLIANCE |
