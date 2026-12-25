import {
  TICKET_DRILL_CHAOS_FORM_FIELDS,
  TicketDrillType,
  TicketType,
  type TicketDetailResponse,
  type TicketDrillRequest,
  type TicketDrillResponse,
  type TicketFormValues,
} from "../schemas";

/** The drill fields of the ticket form. */
export type TicketDrillFormValues = Pick<
  TicketFormValues,
  | "drillType"
  | "drillRunbookId"
  | "drillPlaybookId"
  | "drillIntervalMonths"
  | "drillHypothesis"
  | "drillScope"
  | "drillAllowedFaults"
  | "drillAbortConditions"
  | "drillRollback"
  | "drillScenario"
  | "drillSuccessCriteria"
  | "drillOutcome"
>;

/** The empty chaos experiment fields. Empty strings, so their text areas stay controlled. */
const EMPTY_CHAOS_FORM_VALUES = {
  drillHypothesis: "",
  drillScope: "",
  drillAllowedFaults: "",
  drillAbortConditions: "",
  drillRollback: "",
} as const satisfies Partial<TicketDrillFormValues>;

/** The drill fields of a new ticket, or of a ticket of another type. */
export const EMPTY_TICKET_DRILL_FORM_VALUES: TicketDrillFormValues = {
  drillType: undefined,
  drillRunbookId: undefined,
  drillPlaybookId: undefined,
  drillIntervalMonths: undefined,
  ...EMPTY_CHAOS_FORM_VALUES,
  drillScenario: "",
  drillSuccessCriteria: "",
  drillOutcome: undefined,
};

/** The drill fields of a loaded ticket; empty for a ticket that is not a drill. */
export function ticketDrillFormValues(
  ticket: Pick<TicketDetailResponse, "drill">
): TicketDrillFormValues {
  if (!ticket.drill) {
    return { ...EMPTY_TICKET_DRILL_FORM_VALUES };
  }
  return {
    drillType: ticket.drill.type,
    drillRunbookId: ticket.drill.runbookId ?? undefined,
    drillPlaybookId: ticket.drill.playbookId ?? undefined,
    drillIntervalMonths: ticket.drill.intervalMonths ?? undefined,
    drillHypothesis: ticket.drill.hypothesis ?? "",
    drillScope: ticket.drill.scope ?? "",
    drillAllowedFaults: ticket.drill.allowedFaults ?? "",
    drillAbortConditions: ticket.drill.abortConditions ?? "",
    drillRollback: ticket.drill.rollback ?? "",
    drillScenario: ticket.drill.scenario ?? "",
    drillSuccessCriteria: ticket.drill.successCriteria ?? "",
    drillOutcome: ticket.drill.outcome ?? undefined,
  };
}

/**
 * The drill fields a change to `drillType` empties: the runbook unless the
 * new type is a procedure test, the playbook when it is a procedure test (a
 * response exercise needs one and a chaos experiment may name one), and the
 * five experiment fields unless it is a chaos experiment. The server refuses a field the type does not take
 * (422 `KAZ_VAL_094`) instead of dropping it, so the form drops it in view of
 * the user before it is sent.
 */
export function drillFieldsClearedByType(
  drillType: TicketDrillType | undefined
): Partial<TicketDrillFormValues> {
  const cleared: Partial<TicketDrillFormValues> = {};
  if (drillType !== TicketDrillType.PROCEDURE_TEST) {
    cleared.drillRunbookId = undefined;
  }
  if (
    drillType !== TicketDrillType.RESPONSE_EXERCISE &&
    drillType !== TicketDrillType.CHAOS_EXPERIMENT
  ) {
    cleared.drillPlaybookId = undefined;
  }
  if (drillType !== TicketDrillType.CHAOS_EXPERIMENT) {
    Object.assign(cleared, EMPTY_CHAOS_FORM_VALUES);
  }
  return cleared;
}

/**
 * Whether the drill fields hold everything a drill needs, by the rule the
 * form schema and the server check: a drill type, then a runbook for a
 * procedure test, a playbook for a response exercise, or the five experiment
 * fields, not blank, for a chaos experiment.
 */
export function isTicketDrillFormComplete(values: TicketDrillFormValues): boolean {
  if (values.drillType === TicketDrillType.PROCEDURE_TEST) return !!values.drillRunbookId;
  if (values.drillType === TicketDrillType.RESPONSE_EXERCISE) return !!values.drillPlaybookId;
  if (values.drillType === TicketDrillType.CHAOS_EXPERIMENT) {
    return TICKET_DRILL_CHAOS_FORM_FIELDS.every((field) => !!values[field]?.trim());
  }
  return false;
}

/** The drill part of a create or update request. */
export interface TicketDrillRequestFields {
  drill?: TicketDrillRequest;
}

/**
 * The drill part of a create or update request. Only a DRILL ticket sends it:
 * the server refuses drill details on any other type and clears them itself
 * when a drill ticket changes type. A procedure test sends its runbook, a
 * response exercise its playbook, and a chaos experiment its five fields,
 * trimmed, with the playbook under test when one is chosen; each leaves out
 * what the others take, because the server refuses it. The drill's control is the ticket's
 * own `controlId`, sent with the ticket fields. Every type sends its scenario,
 * success criteria and outcome; an empty one is left out, which clears it.
 *
 * An update passes the stored drill and sends the drill details only when the
 * form changed them, because the server keeps the stored details when they are
 * absent but checks every sent runbook. A finished drill whose runbook was
 * deleted since stays editable that way. A create passes nothing and always
 * sends them.
 */
export function ticketDrillRequestFields(
  values: Pick<TicketFormValues, "type"> & TicketDrillFormValues,
  storedDrill?: TicketDrillResponse | null
): TicketDrillRequestFields {
  if (values.type !== TicketType.DRILL || !values.drillType) {
    return {};
  }
  const drill = drillRequest(values);
  if (!drill) {
    return {};
  }
  const scenario = values.drillScenario?.trim();
  const successCriteria = values.drillSuccessCriteria?.trim();
  const request: TicketDrillRequest = {
    ...drill,
    ...(scenario ? { scenario } : {}),
    ...(successCriteria ? { successCriteria } : {}),
    ...(values.drillOutcome ? { outcome: values.drillOutcome } : {}),
  };
  if (storedDrill && isSameDrill(request, storedDrill)) {
    return {};
  }
  return { drill: request };
}

/**
 * The drill details of the form its type decides, or null while a procedure test has no
 * runbook or a response exercise no playbook.
 */
function drillRequest(values: TicketDrillFormValues): TicketDrillRequest | null {
  const intervalMonths = values.drillIntervalMonths ?? null;
  if (values.drillType === TicketDrillType.PROCEDURE_TEST) {
    if (!values.drillRunbookId) {
      return null;
    }
    return { type: values.drillType, runbookId: values.drillRunbookId, intervalMonths };
  }
  if (values.drillType === TicketDrillType.RESPONSE_EXERCISE) {
    if (!values.drillPlaybookId) {
      return null;
    }
    return { type: values.drillType, playbookId: values.drillPlaybookId, intervalMonths };
  }
  if (values.drillType === TicketDrillType.CHAOS_EXPERIMENT) {
    return {
      type: values.drillType,
      ...(values.drillPlaybookId ? { playbookId: values.drillPlaybookId } : {}),
      intervalMonths,
      hypothesis: values.drillHypothesis?.trim() ?? "",
      scope: values.drillScope?.trim() ?? "",
      allowedFaults: values.drillAllowedFaults?.trim() ?? "",
      abortConditions: values.drillAbortConditions?.trim() ?? "",
      rollback: values.drillRollback?.trim() ?? "",
    };
  }
  return null;
}

function isSameDrill(drill: TicketDrillRequest, stored: TicketDrillResponse): boolean {
  return (
    drill.type === stored.type &&
    (drill.runbookId ?? null) === (stored.runbookId ?? null) &&
    (drill.playbookId ?? null) === (stored.playbookId ?? null) &&
    drill.intervalMonths === (stored.intervalMonths ?? null) &&
    (drill.hypothesis ?? null) === (stored.hypothesis ?? null) &&
    (drill.scope ?? null) === (stored.scope ?? null) &&
    (drill.allowedFaults ?? null) === (stored.allowedFaults ?? null) &&
    (drill.abortConditions ?? null) === (stored.abortConditions ?? null) &&
    (drill.rollback ?? null) === (stored.rollback ?? null) &&
    (drill.scenario ?? null) === (stored.scenario ?? null) &&
    (drill.successCriteria ?? null) === (stored.successCriteria ?? null) &&
    (drill.outcome ?? null) === (stored.outcome ?? null)
  );
}
