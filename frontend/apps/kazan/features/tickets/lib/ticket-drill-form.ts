import {
  TicketType,
  type TicketDetailResponse,
  type TicketDrillRequest,
  type TicketFormValues,
} from "../schemas";

/** The drill fields of the ticket form. */
export type TicketDrillFormValues = Pick<
  TicketFormValues,
  "drillType" | "drillPlaybookId" | "drillIntervalMonths" | "drillRiskIds" | "drillControlIds"
>;

/** The drill fields of a new ticket, or of a ticket of another type. */
export const EMPTY_TICKET_DRILL_FORM_VALUES: TicketDrillFormValues = {
  drillType: undefined,
  drillPlaybookId: undefined,
  drillIntervalMonths: undefined,
  drillRiskIds: [],
  drillControlIds: [],
};

/** The drill fields of a loaded ticket; empty for a ticket that is not a drill. */
export function ticketDrillFormValues(
  ticket: Pick<TicketDetailResponse, "drill" | "risks" | "controls">
): TicketDrillFormValues {
  if (!ticket.drill) {
    return { ...EMPTY_TICKET_DRILL_FORM_VALUES };
  }
  return {
    drillType: ticket.drill.type,
    drillPlaybookId: ticket.drill.playbookId,
    drillIntervalMonths: ticket.drill.intervalMonths ?? undefined,
    drillRiskIds: ticket.risks?.map((risk) => risk.id) ?? [],
    drillControlIds: ticket.controls?.map((control) => control.id) ?? [],
  };
}

/** The drill part of a create or update request. */
export interface TicketDrillRequestFields {
  drill?: TicketDrillRequest;
  riskIds?: string[];
  controlIds?: string[];
}

/**
 * The drill part of a create or update request. Only a DRILL ticket sends it:
 * the server refuses drill details, risks or controls on any other type, and
 * clears them itself when a drill ticket changes type. The risk and control
 * lists are always sent for a drill, so an update replaces the stored links
 * with what the form shows.
 */
export function ticketDrillRequestFields(
  values: Pick<TicketFormValues, "type"> & TicketDrillFormValues
): TicketDrillRequestFields {
  if (values.type !== TicketType.DRILL || !values.drillType || !values.drillPlaybookId) {
    return {};
  }
  return {
    drill: {
      type: values.drillType,
      playbookId: values.drillPlaybookId,
      intervalMonths: values.drillIntervalMonths ?? null,
    },
    riskIds: values.drillRiskIds ?? [],
    controlIds: values.drillControlIds ?? [],
  };
}
