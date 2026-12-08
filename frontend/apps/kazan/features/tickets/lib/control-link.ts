import { TICKET_NO_CONTROL_VALUE, type TicketUpdateRequest } from "../schemas";

/** The control a new ticket is created with: none for the "no control" choice. */
export function controlIdForCreate(formControlId: string | undefined): string | undefined {
  return formControlId && formControlId !== TICKET_NO_CONTROL_VALUE ? formControlId : undefined;
}

/**
 * The control fields of a ticket update. The control is sent only when it
 * changed, and "no control" maps to `clearControl` only when the ticket has a
 * control to clear, because an omitted `controlId` keeps the current link.
 * A guest is sent no control, so the form shows "no control" for a ticket
 * that may have one; with no current control the update leaves it alone.
 */
export function controlLinkUpdate(
  formControlId: string | undefined,
  currentControlId: string | undefined,
): Pick<TicketUpdateRequest, "controlId" | "clearControl"> {
  const wantsNoControl = formControlId === TICKET_NO_CONTROL_VALUE;
  const controlId =
    formControlId && !wantsNoControl && formControlId !== currentControlId
      ? formControlId
      : undefined;
  const clearControl = wantsNoControl && !!currentControlId ? true : undefined;
  return { controlId, clearControl };
}
