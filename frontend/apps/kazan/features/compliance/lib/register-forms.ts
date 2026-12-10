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
  type AssetDetailResponse,
  type AssetFormInput,
  type AssetFormValues,
  type AssetCreateRequest,
  type AssetUpdateRequest,
  type EvidenceControl,
  type EvidenceDetailResponse,
  type EvidenceFormInput,
  type EvidenceFormValues,
  type EvidenceCreateRequest,
  type EvidenceUpdateRequest,
  type PolicyDetailResponse,
  type PolicyFormInput,
  type PolicyFormValues,
  type PolicyCreateRequest,
  type PolicyUpdateRequest,
  type RiskDetailResponse,
  type RiskFormInput,
  type RiskFormValues,
  type RiskCreateRequest,
  type RiskUpdateRequest,
} from "../schemas";

/*
 * Defaults and request bodies of the asset, risk, evidence and policy dialogs. Text
 * fields hold "" for no value; the request sends null for it, which clears
 * the stored value. An edit carries the version of the copy the form was
 * filled from, so the server refuses the save when someone changed the item
 * since; the version is always sent, 0 included.
 */

function orNull(value: string): string | null {
  return value === "" ? null : value;
}

// ── Asset ───────────────────────────────────────────────────────────

/**
 * Form values of the create dialog, or of the edit dialog for `asset`. A
 * discovered find not yet reviewed has no owner role or levels; the form
 * starts those as for a new asset.
 */
export function assetFormDefaults(asset?: AssetDetailResponse): AssetFormInput {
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
    ownerRole: asset.ownerRole ?? "",
    location: asset.location ?? "",
    confidentiality: asset.confidentiality ?? CiaLevel.MEDIUM,
    integrity: asset.integrity ?? CiaLevel.MEDIUM,
    availability: asset.availability ?? CiaLevel.MEDIUM,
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
export function assetRetireDefaults(asset: AssetDetailResponse): AssetFormInput {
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

/**
 * Form values of the create dialog, or of the edit dialog for `risk`. The
 * links come from the detail's stored id sets, so a saved link is kept even
 * when the picker has not loaded it.
 */
export function riskFormDefaults(risk?: RiskDetailResponse): RiskFormInput {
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
      controlIds: [],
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
    assetIds: [...risk.assetIds],
    controlIds: [...risk.controlIds],
    vulnerabilityIds: [...risk.vulnerabilityIds],
  };
}

/**
 * The request body. A draft sends no approval date or approvers, which the
 * server refuses on a draft; a risk under review keeps those of its last
 * approval. The justification is always sent, so switching the treatment
 * back and forth loses nothing.
 */
export function riskFormToRequest(values: RiskFormValues): RiskCreateRequest {
  const approved = values.approval !== RiskApproval.DRAFT;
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

/**
 * The edit request body, based on the risk copy at `version`, with the full
 * sets of control and vulnerability links the form holds.
 */
export function riskFormToUpdateRequest(
  values: RiskFormValues,
  version: number
): RiskUpdateRequest {
  return {
    ...riskFormToRequest(values),
    controlIds: values.controlIds,
    vulnerabilityIds: values.vulnerabilityIds,
    version,
  };
}

// ── Evidence ────────────────────────────────────────────────────────

/** Form values of the create dialog, or of the edit dialog for `evidence`. */
export function evidenceFormDefaults(evidence?: EvidenceDetailResponse): EvidenceFormInput {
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
    controlIds: [...evidence.controlIds],
  };
}

/** True for the types whose source is a ticket: a ticket, or a drill ticket. */
export function citesTicket(type: EvidenceType): boolean {
  return type === EvidenceType.TICKET || type === EvidenceType.DRILL;
}

/**
 * The control a drill ticket exercises, read from the listed tickets: null
 * when the ticket is not among them or has no control, which the reader
 * cannot tell apart from a control hidden from them.
 */
export function drillTicketControl(
  ticketId: string,
  tickets: readonly { id: string; control?: EvidenceControl | null }[]
): EvidenceControl | null {
  if (ticketId === "") return null;
  return tickets.find((ticket) => ticket.id === ticketId)?.control ?? null;
}

/**
 * The control ids with the drill's control added when it is missing. A drill
 * evidence whose controls leave out the control the drill exercises is
 * refused on save, so the form starts from a set that holds it. The same
 * array comes back when it already holds the control.
 */
export function withDrillControl(controlIds: string[], drillControlId: string): string[] {
  if (controlIds.includes(drillControlId)) return controlIds;
  return [...controlIds, drillControlId];
}

/** The request body: only the source of the chosen type is set, the others are null. */
export function evidenceFormToRequest(values: EvidenceFormValues): EvidenceCreateRequest {
  return {
    title: values.title,
    description: orNull(values.description),
    type: values.type,
    pullRequestId:
      values.type === EvidenceType.PULL_REQUEST ? pullRequestIdFromInput(values.pullRequest) : null,
    ticketId: citesTicket(values.type) ? orNull(values.ticketId) : null,
    backupRunId: values.type === EvidenceType.BACKUP_RUN ? orNull(values.backupRunId) : null,
    collectedAt: values.collectedAt,
    validUntil: orNull(values.validUntil),
  };
}

/** The edit request body, based on the evidence copy at `version`, with the full set of controls. */
export function evidenceFormToUpdateRequest(
  values: EvidenceFormValues,
  version: number
): EvidenceUpdateRequest {
  return { ...evidenceFormToRequest(values), controlIds: values.controlIds, version };
}

// ── Policy ──────────────────────────────────────────────────────────

/** Owner role a new policy starts with: the CISO owns the security policies. */
export const POLICY_DEFAULT_OWNER_ROLE = "CISO";

/** Form values of the create dialog, or of the edit dialog for `policy`. */
export function policyFormDefaults(policy?: PolicyDetailResponse): PolicyFormInput {
  if (!policy) {
    return {
      title: "",
      ownerRole: POLICY_DEFAULT_OWNER_ROLE,
      body: "",
      controlIds: [],
    };
  }
  return {
    title: policy.title,
    ownerRole: policy.ownerRole,
    body: policy.body,
    controlIds: [...policy.controlIds],
  };
}

/** The request body. The Markdown text is sent as written, so its layout is kept. */
export function policyFormToRequest(values: PolicyFormValues): PolicyCreateRequest {
  return {
    title: values.title,
    ownerRole: values.ownerRole,
    body: values.body,
    controlIds: values.controlIds,
  };
}

/** The edit request body, based on the policy copy at `version`, with the full set of controls. */
export function policyFormToUpdateRequest(
  values: PolicyFormValues,
  version: number
): PolicyUpdateRequest {
  return { ...policyFormToRequest(values), version };
}
