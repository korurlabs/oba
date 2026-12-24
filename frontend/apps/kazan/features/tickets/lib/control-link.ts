import { TICKET_NO_CONTROL_VALUE, type TicketUpdateRequest } from "../schemas";

/** The control a new ticket is created with: none for the "no control" choice. */
export function controlIdForCreate(formControlId: string | undefined): string | undefined {
  return formControlId && formControlId !== TICKET_NO_CONTROL_VALUE ? formControlId : undefined;
}

/**
 * The control a ticket update changes, laid over the detail by
 * `toTicketUpdateRequest`. An unchanged control is left out, so the update
 * keeps the stored link; "no control" clears it with null.
 */
export function controlLinkUpdate(
  formControlId: string | undefined,
  currentControlId: string | undefined,
): Partial<Pick<TicketUpdateRequest, "controlId">> {
  if (!formControlId || formControlId === currentControlId) return {};
  if (formControlId === TICKET_NO_CONTROL_VALUE) {
    return currentControlId ? { controlId: null } : {};
  }
  return { controlId: formControlId };
}
