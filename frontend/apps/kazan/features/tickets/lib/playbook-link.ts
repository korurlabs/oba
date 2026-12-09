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
 * The playbook fields of a ticket update. Only an INCIDENT sends them: a
 * ticket moved off INCIDENT loses its playbook on the server, which refuses
 * one sent with another type. The playbook is sent only when it changed, and
 * "no playbook" maps to `clearPlaybook` only when there is one to clear,
 * because an omitted `playbookId` keeps the stored one.
 */
export function playbookLinkUpdate(
  type: TicketType | undefined,
  formPlaybookId: string | undefined,
  currentPlaybookId: string | null | undefined
): Pick<TicketUpdateRequest, "playbookId" | "clearPlaybook"> {
  if (type !== TicketType.INCIDENT) return {};
  const wantsNoPlaybook = formPlaybookId === TICKET_NO_PLAYBOOK_VALUE;
  if (wantsNoPlaybook) return currentPlaybookId ? { clearPlaybook: true } : {};
  if (!formPlaybookId || formPlaybookId === currentPlaybookId) return {};
  return { playbookId: formPlaybookId };
}
