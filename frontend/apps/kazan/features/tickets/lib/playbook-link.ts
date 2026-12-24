import {
  TICKET_NO_PLAYBOOK_VALUE,
  TicketType,
  type TicketCreateRequest,
  type TicketUpdateRequest,
} from "../schemas";

/**
 * The playbook a new ticket is created with. Only an INCIDENT names one (the
 * server refuses it on any other type), and "no playbook" sends none.
 */
export function playbookIdForCreate(
  type: TicketType | undefined,
  formPlaybookId: string | undefined
): Pick<TicketCreateRequest, "playbookId"> {
  if (type !== TicketType.INCIDENT) return {};
  if (!formPlaybookId || formPlaybookId === TICKET_NO_PLAYBOOK_VALUE) return {};
  return { playbookId: formPlaybookId };
}

/**
 * The playbook a ticket update changes, laid over the detail by
 * `toTicketUpdateRequest`. Only an INCIDENT names one: any other type sends
 * null, which the server requires. An unchanged playbook is left out, so the
 * update keeps the stored one; "no playbook" clears it with null.
 */
export function playbookLinkUpdate(
  type: TicketType | undefined,
  formPlaybookId: string | undefined,
  currentPlaybookId: string | null | undefined
): Partial<Pick<TicketUpdateRequest, "playbookId">> {
  if (type !== TicketType.INCIDENT) return { playbookId: null };
  if (!formPlaybookId || formPlaybookId === currentPlaybookId) return {};
  if (formPlaybookId === TICKET_NO_PLAYBOOK_VALUE) {
    return currentPlaybookId ? { playbookId: null } : {};
  }
  return { playbookId: formPlaybookId };
}
