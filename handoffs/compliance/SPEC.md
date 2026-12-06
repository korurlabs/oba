# Spec: Compliance in Kazan

Status: draft, 2026-12-05 · Owner: Merthan Tukus (CISO)

## 1. Goal

Kazan → **Compliance** is where certification readiness is managed live, for several frameworks:
ISO/IEC 27001 now, NIS2, SOC 2 and ISO/IEC 27017/27018/27701 later. One control counts for every
framework it satisfies.

Kalkan stays the place for documentation (policies, procedures, methods, the change register);
compliance is operations and lives in Kazan.

> Frameworks set requirements, controls fulfil requirements and protect assets, evidence proves controls.

## 2. Entities

```
Framework 1──n Requirement n──m Control n──m Asset
                │  (parent)         │
           Applicability        Evidence ──→ PullRequest | Ticket | BackupRun | Attachment
           (per org = SoA)
```

| Entity | Key | Maintained by | Scope |
|---|---|---|---|
| Framework | `ISO27001:2022` | seed | global |
| Requirement | `ISO27001:2022/A.8.13` | seed | global |
| Applicability | – | owners, admins | per organization × requirement |
| Control | `DA-07` | owners, admins | per organization |
| Asset | `BM-01` | owners, admins | per organization |
| Evidence | `BW-01` | owners, admins | per organization |

### 2.1 Framework (seeded, global, read-only)

| Field | Type | Example |
|---|---|---|
| key | string, unique | `ISO27001:2022`, `NIS2`, `SOC2:2017` |
| name | string | ISO/IEC 27001 |
| version | string | 2022 |
| publisher | string | ISO/IEC |
| description | text | our own short description |

### 2.2 Requirement (seeded, global, read-only)

One item of a framework, whatever the framework calls it: an ISO clause or Annex A control, a NIS2
article, a SOC 2 criterion.

| Field | Type | Example |
|---|---|---|
| framework | → Framework | ISO27001:2022 |
| code | string, unique per framework | `A.8.13`, `9.2.1`, `21.2.c`, `CC6.1` |
| title | string | Information backup |
| summary | text | our own short description |
| parent | → Requirement, nullable | `A.8` |
| kind | enum `GROUP`, `REQUIREMENT` | REQUIREMENT |
| sort_order | int | display order among siblings |

**Hierarchy.** `parent` makes the requirements a tree of any depth, so each framework keeps its own
structure:

```
ISO27001:2022
├── 4 Context of the organization            GROUP
│   ├── 4.1 Understanding the organization     REQUIREMENT
│   └── …
├── 9 Performance evaluation                  GROUP
│   └── 9.2 Internal audit                     GROUP
│       ├── 9.2.1 General                       REQUIREMENT
│       └── 9.2.2 Internal audit programme      REQUIREMENT
└── Annex A                                   GROUP
    └── A.8 Technological controls              GROUP
        └── A.8.13 Information backup           REQUIREMENT

NIS2
└── Art. 21 Cybersecurity risk-management measures   GROUP
    └── 21.2 Measures                                  GROUP
        └── 21.2.c Business continuity, backup         REQUIREMENT

SOC2:2017
└── CC6 Logical and physical access                  GROUP
    └── CC6.1 Logical access security                  REQUIREMENT
```

- Only `REQUIREMENT` nodes link to controls and carry applicability.
- A `GROUP` shows the aggregate of its children (count per status, readiness %).

**Copyright.** ISO and AICPA texts are copyrighted: the seed holds only code, title and our own
summary, never the text of the standard. The NIS2 directive is EU law and free to quote.

### 2.3 Applicability (per organization × requirement)

Without a row a requirement counts as applicable.

| Field | Type |
|---|---|
| requirement | → Requirement (kind REQUIREMENT) |
| applicable | boolean |
| justification | text (required when not applicable) |
| updated_by, updated_at | |

Applicability plus the derived status (section 3) is the **Statement of Applicability**.

### 2.4 Control (today's cyberscore check, renamed)

| Field | Type | New? |
|---|---|---|
| key | string, unique per organization, e.g. `DA-07` | **new**, split from the name |
| name | string | |
| description | text | |
| expected | text | |
| weight | int 1–100 | |
| sort_order | int | |
| category | enum (the current domains) | |
| outcome | enum `TODO`, `PASS`, `PARTIAL`, `FAIL`, `NO_LICENSE`, `NOT_APPLICABLE` | |
| status | enum `NOT_STARTED`, `IN_PROGRESS`, `DONE`, `NOT_APPLICABLE` | |

Links: → Requirement (n:m), → Asset (n:m), ← Evidence (n:m).

### 2.5 Asset

| Field | Type |
|---|---|
| key | `BM-NN`, number never reused |
| name, description | |
| type | enum `INFORMATION`, `SOFTWARE`, `SERVICE`, `INFRASTRUCTURE`, `DEVICE`, `ACCOUNT`, `PHYSICAL` |
| owner | → user, nullable |
| classification | enum, taken from the Kalkan classification scheme |
| status | enum `ACTIVE`, `RETIRED` |
| retired_reason | text, required when retired |

Links: ← Control.

### 2.6 Evidence

| Field | Type |
|---|---|
| key | `BW-NN`, number never reused |
| title | string |
| description | text: what it proves |
| type | enum, see below |
| pull_request_id | → Kazan pull request, set only for `PULL_REQUEST` |
| ticket_id | → Kazan ticket, set only for `TICKET` |
| backup_run_id | → backup run, set only for `BACKUP_RUN` (column added with the backup feature) |
| collected_at | date |
| collected_by | → user |
| valid_until | date, nullable (periodic evidence such as access reviews) |

`type` says where the proof comes from:

| Value | Source | Example |
|---|---|---|
| `PULL_REQUEST` | `pull_request_id` → Kazan pull request | korurlabs/kara#207, logs outside the cluster |
| `TICKET` | `ticket_id` → Kazan ticket, incidents (`TicketType.INCIDENT`) included | offboarding ticket, quarterly access review, incident of a failed backup |
| `BACKUP_RUN` | `backup_run_id` → backup run | daily run of senseyprodsa; available once the backup feature after oba#91 is merged |
| `FILE` | one or more shrine Attachments, `entity_type` `EVIDENCE` | penetration test report, data processing agreement, meeting minutes, `az` output |

Rules:

- Exactly one source per evidence item: the column that matches `type` is set and the others are
  null (database check constraint). `FILE` requires at least one attachment (application check).
- Real foreign keys, not a generic `source_id`: the database guarantees the target exists, and a
  pull request or ticket shows which evidence it is.
- What the evidence shows is in `title` and `description`; its context comes from the controls it
  is linked to. There are no subject types such as access review or backup.
- A new source later is a new enum value plus a new column.

Links: → Control (n:m).

## 3. Derived values (computed on read, never stored)

**Requirement status**, from its linked controls:

| Status | When |
|---|---|
| `NOT_APPLICABLE` | applicability is no |
| `GAP` | applicable, no control linked |
| `MET` | all linked controls `PASS` |
| `PARTIAL` | at least one `PASS` or `PARTIAL` |
| `NOT_MET` | all linked controls `FAIL` or `NO_LICENSE` |
| `UNKNOWN` | linked controls only `TODO` |

Controls with outcome `NOT_APPLICABLE` are ignored.

**Readiness per framework** = (MET + ½ PARTIAL) / applicable requirements, with the list of gaps.
Every seeded framework shows its readiness; there is no per-organization choice of frameworks.

**Compliance score** = as today: the weighted outcome of the controls per category, with the daily
trend (the renamed cyberscore).

## 4. Access

As the cyberscore today: members read, owners and admins write, guests have no access. Frameworks
and requirements are read-only for everyone.

## 5. Structure

### 5.1 Backend: `backend/src/main/java/com/korur/oba/apps/kazan/compliance/`

```
compliance/
├── score/         score, trend, readiness per framework      (from cyberscore)
├── framework/     Framework
├── requirement/   Requirement, Applicability, derived status
├── control/       Control, links control↔requirement, control↔asset
├── asset/         Asset
├── evidence/      Evidence, links evidence↔control
└── settings/      key prefixes and counters (BM, BW)
```

Each with the usual layers: `constant/ controller/ dto/ entity/ enums/ mapper/ repository/
service/ validator/`.

### 5.2 Database: `backend/src/main/resources/db/migration/`

```
V1_2_x__Kazan_Rename_Cyberscore_To_Compliance.sql    cyberscore_* → compliance_*, checks → controls, + key
V1_2_x__Kazan_Create_Compliance_Frameworks.sql        frameworks, requirements, applicability,
                                                      control_requirements
V1_2_x__Kazan_Seed_Framework_ISO27001_2022.sql        clauses 4–10 + Annex A (93), with hierarchy
V1_2_x__Kazan_Create_Compliance_Assets_Evidence.sql   assets, evidence, link tables, key settings,
                                                      EVIDENCE in shrine_storage_entity_type_enum
V1_2_x__Kazan_Seed_Framework_NIS2.sql                 later
V1_2_x__Kazan_Seed_Framework_SOC2_2017.sql            later
```

Seeded tables carry no `organization_id`; per-organization tables follow the existing isolation
and cascade rules.

### 5.3 API

```
GET  /kazan/compliance                         score + readiness per framework
GET  /kazan/compliance/trend
     /kazan/compliance/controls[/{id}]          + /outcome, /status, /requirements, /assets
     /kazan/compliance/frameworks[/{key}]       + /requirements (tree with status = SoA)
     /kazan/compliance/requirements/{id}        + /applicability
     /kazan/compliance/assets[/{id}]
     /kazan/compliance/evidence[/{id}]          + /controls
```

### 5.4 Frontend: `frontend/apps/kazan/`

```
app/[locale]/(dashboard)/compliance/
├── page.tsx                       Compliance Score: score, trend, readiness per framework
├── controls/page.tsx
├── assets/page.tsx
├── evidence/page.tsx
└── frameworks/
    ├── page.tsx                   frameworks with readiness
    └── [frameworkKey]/page.tsx    requirement tree with status = SoA, gaps
features/compliance/{score,controls,assets,evidence,frameworks}/
```

- Sidebar: **Compliance Score** → `/compliance`, sections as tabs.
- Vulnerabilities stays its own menu item.
- TR and EN.

### 5.5 CLI: `cli/oba/cmd/apps/kazan/compliance/`

```
oba kazan compliance show | trend
oba kazan compliance framework   list | get
oba kazan compliance requirement list | get | applicability
oba kazan compliance control     list | get | create | update | delete | outcome | status | link
oba kazan compliance asset       list | get | create | update | delete
oba kazan compliance evidence    list | get | create | update | delete | link
```

`oba kazan cyberscore …` is removed; no alias is kept.

## 6. Data and Kalkan

- The 87 checks become controls; the key is parsed from the name
  (`DA-07 No immutable …` → key `DA-07`, name `No immutable …`).
- The controls are mapped to ISO 27001 requirements: proposed by an agent, reviewed by the CISO.
- Imported from Kalkan: assets BM-01 to BM-26 (BM-18 as retired, with its reason) and the 28
  evidence pages.
- Kalkan afterwards: the asset, evidence and Statement of Applicability pages become pointers to
  Kazan. Policies, procedures and the risk method stay.
- Moving the asset inventory (A.5.9) and the SoA (clause 6.1.3 d) is an ISMS change: a change plan
  in Kalkan, approved by the CEO and the CISO, before phase 3.

## 7. Phases

| # | Content | Visible result |
|---|---|---|
| 1 | Rename: cyberscore → compliance, check → control, + key, no aliases | sidebar "Compliance Score", `/compliance/controls` |
| 2 | Framework, requirement (hierarchy), applicability; seed ISO 27001:2022; map controls | SoA page, ISO readiness % |
| 3 | Asset and evidence with links; import from Kalkan (after the ISMS change) | inventory and evidence in Kazan |
| 4 | Seed NIS2 and SOC 2; map controls | readiness and gaps per framework |

## 8. Out of scope

- **Risk.** The register stays in Kalkan; it would be added as `compliance/risk/`, linked to assets,
  controls and vulnerabilities.
- Choosing frameworks per organization (scope, target date, certification status).
- Tests (automated control checks).
- **Vulnerabilities.** They stay as they are in Kazan, unlinked. Links to assets and controls, and
  evidence that a vulnerability was fixed, are a later change.
- Enforced rules such as "every vulnerability needs a risk".
- Supplier, policy, training and audit finding as entities; NIS2 and SOC 2 ask for them, until
  then they are controls.
- Expiry warnings for evidence.
- Refining the evidence types beyond the four of v1 (for example a Kalkan page or an Oba audit log
  entry as source).
