import { todayDateOnly } from "@oba/shared/lib/date-only";
import { pullRequestIdFromInput } from "./evidence-source";
import {
  AssetCategory,
  AssetStatus,
  CiaLevel,
  EvidenceType,
  RiskApproval,
  RiskStatus,
  RiskTreatment,
  type Asset,
  type AssetFormInput,
  type AssetFormValues,
  type AssetCreateRequest,
  type AssetUpdateRequest,
  type Evidence,
  type EvidenceFormInput,
  type EvidenceFormValues,
  type EvidenceCreateRequest,
  type EvidenceUpdateRequest,
  type Risk,
  type RiskFormInput,
  type RiskFormValues,
  type RiskCreateRequest,
  type RiskUpdateRequest,
} from "../schemas";

/*
 * Defaults and request bodies of the asset, risk and evidence dialogs. Text
 * fields hold "" for no value; the request sends null for it, which clears
 * the stored value. An edit carries the version of the copy the form was
 * filled from, so the server refuses the save when someone changed the item
 * since; the version is always sent, 0 included.
 */

function orNull(value: string): string | null {
  return value === "" ? null : value;
}

// ── Asset ───────────────────────────────────────────────────────────

/** Form values of the create dialog, or of the edit dialog for `asset`. */
export function assetFormDefaults(asset?: Asset): AssetFormInput {
  if (!asset) {
    return {
      name: "",
      category: AssetCategory.SOFTWARE,
      ownerRole: "",
      location: "",
      confidentiality: CiaLevel.MEDIUM,
      integrity: CiaLevel.MEDIUM,
      availability: CiaLevel.MEDIUM,
      description: "",
      status: AssetStatus.ACTIVE,
      retirementReason: "",
    };
  }
  return {
    name: asset.name,
    category: asset.category,
    ownerRole: asset.ownerRole,
    location: asset.location ?? "",
    confidentiality: asset.confidentiality,
    integrity: asset.integrity,
    availability: asset.availability,
    description: asset.description ?? "",
    status: asset.status,
    retirementReason: asset.retirementReason ?? "",
  };
}

/**
 * Form values of the edit dialog for `asset`, set to retired, for an asset
 * whose delete was refused because risks still hold it. The reader only adds
 * the reason.
 */
export function assetRetireDefaults(asset: Asset): AssetFormInput {
  return { ...assetFormDefaults(asset), status: AssetStatus.RETIRED };
}

/** The request body; an active asset sends no retirement reason. */
export function assetFormToRequest(values: AssetFormValues): AssetCreateRequest {
  return {
    name: values.name,
    category: values.category,
    ownerRole: values.ownerRole,
    location: orNull(values.location),
    confidentiality: values.confidentiality,
    integrity: values.integrity,
    availability: values.availability,
    description: orNull(values.description),
    status: values.status,
    retirementReason:
      values.status === AssetStatus.RETIRED ? orNull(values.retirementReason) : null,
  };
}

/** The edit request body, based on the asset copy at `version`. */
export function assetFormToUpdateRequest(
  values: AssetFormValues,
  version: number
): AssetUpdateRequest {
  return { ...assetFormToRequest(values), version };
}

// ── Risk ────────────────────────────────────────────────────────────

/**
 * Owner role a new risk starts with: the CISO answers for information
 * security risk unless the risk is handed to another role.
 */
export const RISK_DEFAULT_OWNER_ROLE = "CISO";

/** Form values of the create dialog, or of the edit dialog for `risk`. */
export function riskFormDefaults(risk?: Risk): RiskFormInput {
  if (!risk) {
    return {
      title: "",
      category: "",
      description: "",
      ownerRole: RISK_DEFAULT_OWNER_ROLE,
      likelihood: "3",
      impact: "3",
      treatment: RiskTreatment.REDUCTION,
      treatmentPlan: "",
      residualLevel: null,
      status: RiskStatus.OPEN,
      approval: RiskApproval.DRAFT,
      approvedOn: "",
      approvedBy: "",
      acceptanceJustification: "",
      assetIds: [],
      requirementIds: [],
      vulnerabilityIds: [],
    };
  }
  return {
    title: risk.title,
    category: risk.category ?? "",
    description: risk.description ?? "",
    ownerRole: risk.ownerRole,
    likelihood: String(risk.likelihood),
    impact: String(risk.impact),
    treatment: risk.treatment,
    treatmentPlan: risk.treatmentPlan ?? "",
    residualLevel: risk.residualLevel,
    status: risk.status,
    approval: risk.approval,
    approvedOn: risk.approvedOn ?? "",
    approvedBy: risk.approvedBy ?? "",
    acceptanceJustification: risk.acceptanceJustification ?? "",
    assetIds: risk.assets.map((asset) => asset.id),
    requirementIds: risk.requirements.map((requirement) => requirement.id),
    vulnerabilityIds: risk.vulnerabilities.map((vulnerability) => vulnerability.id),
  };
}

/**
 * The request body. A draft sends no approval date or approvers, which the
 * server refuses on a draft. The justification is always sent, so switching
 * the treatment back and forth loses nothing.
 */
export function riskFormToRequest(values: RiskFormValues): RiskCreateRequest {
  const approved = values.approval === RiskApproval.APPROVED;
  return {
    title: values.title,
    category: orNull(values.category),
    description: orNull(values.description),
    ownerRole: values.ownerRole,
    likelihood: values.likelihood,
    impact: values.impact,
    treatment: values.treatment,
    treatmentPlan: orNull(values.treatmentPlan),
    residualLevel: values.residualLevel,
    status: values.status,
    approval: values.approval,
    approvedOn: approved ? orNull(values.approvedOn) : null,
    approvedBy: approved ? orNull(values.approvedBy) : null,
    acceptanceJustification: orNull(values.acceptanceJustification),
    assetIds: values.assetIds,
  };
}

/** The edit request body, based on the risk copy at `version`. */
export function riskFormToUpdateRequest(
  values: RiskFormValues,
  version: number
): RiskUpdateRequest {
  return { ...riskFormToRequest(values), version };
}

/** True when two id lists hold the same ids, in any order. */
export function sameIds(a: readonly string[], b: readonly string[]): boolean {
  if (a.length !== b.length) return false;
  const set = new Set(a);
  return b.every((id) => set.has(id));
}

// ── Evidence ────────────────────────────────────────────────────────

/** Form values of the create dialog, or of the edit dialog for `evidence`. */
export function evidenceFormDefaults(evidence?: Evidence): EvidenceFormInput {
  if (!evidence) {
    return {
      title: "",
      description: "",
      type: EvidenceType.PULL_REQUEST,
      pullRequest: "",
      ticketId: "",
      backupRunId: "",
      stagedFileCount: 0,
      collectedAt: todayDateOnly(),
      validUntil: "",
      controlIds: [],
    };
  }
  return {
    title: evidence.title,
    description: evidence.description ?? "",
    type: evidence.type,
    pullRequest: evidence.pullRequestId ?? "",
    ticketId: evidence.ticketId ?? "",
    backupRunId: evidence.backupRunId ?? "",
    stagedFileCount: 0,
    collectedAt: evidence.collectedAt,
    validUntil: evidence.validUntil ?? "",
    controlIds: evidence.controls.map((control) => control.id),
  };
}

/** The request body: only the source of the chosen type is set, the others are null. */
export function evidenceFormToRequest(values: EvidenceFormValues): EvidenceCreateRequest {
  return {
    title: values.title,
    description: orNull(values.description),
    type: values.type,
    pullRequestId:
      values.type === EvidenceType.PULL_REQUEST ? pullRequestIdFromInput(values.pullRequest) : null,
    ticketId: values.type === EvidenceType.TICKET ? orNull(values.ticketId) : null,
    backupRunId: values.type === EvidenceType.BACKUP_RUN ? orNull(values.backupRunId) : null,
    collectedAt: values.collectedAt,
    validUntil: orNull(values.validUntil),
  };
}

/** The edit request body, based on the evidence copy at `version`. */
export function evidenceFormToUpdateRequest(
  values: EvidenceFormValues,
  version: number
): EvidenceUpdateRequest {
  return { ...evidenceFormToRequest(values), version };
}
