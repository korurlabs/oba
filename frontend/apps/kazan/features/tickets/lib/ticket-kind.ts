/**
 * Ticket kinds.
 *
 * A drill, an incident and an expiration are tickets on the shared
 * endpoints, but each is its own kind of work with its own form: the type is
 * fixed, and the form shows only the fields that matter for that kind. Every
 * other ticket is a generic ticket, whose form offers every field and every
 * type but these, so a generic ticket never turns into one of them by a
 * change of its type (the server refuses that change as well).
 *
 * Not marked "use client": the create page reads the kind of its url on the
 * server for its metadata.
 */

import { MissionRank, TicketType, TicketTypeSchema, type TicketDetailResponse } from "../schemas";

export const TICKET_KINDS = ["drill", "incident", "expiration"] as const;

/** A ticket type that has its own form. */
export type TicketKind = (typeof TICKET_KINDS)[number];

/** The type every ticket of a kind has. */
export const TICKET_KIND_TYPE: Record<TicketKind, TicketType> = {
  drill: TicketType.DRILL,
  incident: TicketType.INCIDENT,
  expiration: TicketType.EXPIRATION,
};

/** The types a generic ticket may take: every type that is not a kind of its own. */
export const GENERIC_TICKET_TYPES: readonly TicketType[] = TicketTypeSchema.options.filter(
  (type) => ticketKindOf(type) === null
);

/** True for a url or stored value that names a kind. */
export function isTicketKind(value: string | null | undefined): value is TicketKind {
  return !!value && (TICKET_KINDS as readonly string[]).includes(value);
}

/** The kind of a ticket of `type`; `null` for a generic ticket. */
export function ticketKindOf(type: TicketType | undefined | null): TicketKind | null {
  if (type === TicketType.DRILL) return "drill";
  if (type === TicketType.INCIDENT) return "incident";
  if (type === TicketType.EXPIRATION) return "expiration";
  return null;
}

/**
 * The properties of the ticket form that a kind can leave out. Title,
 * description, attachments and the type itself are always shown.
 */
export type TicketFormFieldName =
  | "board"
  | "status"
  | "placement"
  | "assignees"
  | "reviewers"
  | "priority"
  | "playbook"
  | "project"
  | "labels"
  | "parent"
  | "drill"
  | "expiration"
  | "milestone"
  | "control"
  | "vulnerability"
  | "dueDate"
  | "weight"
  | "missionRank"
  | "progress";

interface TicketKindFieldProfile {
  /** The fields a new ticket of the kind shows. */
  create: readonly TicketFormFieldName[];
  /** The fields an existing ticket of the kind shows besides those. */
  editAdds: readonly TicketFormFieldName[];
}

/**
 * A drill is planned and proven: who runs it, what it tests, the control it
 * evidences and when it is due. An incident is declared in a hurry: where,
 * how urgent, which playbook and who responds; the rest is filled in while
 * it is worked on. An expiration is a renewal owned ahead of time: what runs
 * out and when, who renews it and who is reminded; the control it evidences
 * can follow once it exists.
 */
const TICKET_KIND_FIELDS: Record<TicketKind, TicketKindFieldProfile> = {
  drill: {
    create: ["board", "assignees", "reviewers", "drill", "control", "dueDate", "priority"],
    editAdds: ["status", "placement", "labels"],
  },
  incident: {
    create: ["board", "priority", "playbook", "assignees"],
    editAdds: ["status", "placement", "reviewers", "control", "vulnerability", "labels", "dueDate"],
  },
  expiration: {
    create: ["board", "assignees", "reviewers", "expiration", "priority"],
    editAdds: ["status", "placement", "labels", "control"],
  },
};

/**
 * Whether the form of a `kind` ticket shows `field`. A generic ticket
 * (`kind` null) shows every field. In edit mode a field the kind leaves out
 * still shows when the ticket holds a value for it (`holdsValue`), so
 * nothing stored is ever out of sight.
 */
export function ticketKindShowsField(
  kind: TicketKind | null,
  mode: "create" | "edit",
  field: TicketFormFieldName,
  holdsValue = false
): boolean {
  if (!kind) return true;
  const profile = TICKET_KIND_FIELDS[kind];
  if (profile.create.includes(field)) return true;
  if (mode === "create") return false;
  return holdsValue || profile.editAdds.includes(field);
}

/**
 * Whether an existing ticket holds a value of its own for `field`, one a new
 * ticket does not start with. A field the ticket's kind leaves out is still
 * shown for such a value, so it can be seen and cleared.
 */
export function ticketHoldsField(
  ticket: TicketDetailResponse | null,
  field: TicketFormFieldName
): boolean {
  if (!ticket) return false;
  switch (field) {
    case "reviewers":
      return (ticket.reviewers?.length ?? 0) > 0;
    case "labels":
      return (ticket.labels?.length ?? 0) > 0;
    case "project":
      return !!ticket.project;
    case "parent":
      return !!ticket.parentTicketId;
    case "milestone":
      return !!ticket.milestone;
    case "control":
      return !!ticket.control;
    case "vulnerability":
      return !!ticket.vulnerability;
    case "playbook":
      return !!ticket.playbookId;
    case "drill":
      return !!ticket.drill;
    case "expiration":
      return !!ticket.expiration;
    case "dueDate":
      return !!ticket.dueDate;
    case "weight":
      return (ticket.weight ?? 1) !== 1;
    case "missionRank":
      return !!ticket.missionRank && ticket.missionRank !== MissionRank.M;
    case "progress":
      return ticket.percentage > 0;
    // Every kind shows these on an existing ticket.
    case "board":
    case "status":
    case "placement":
    case "assignees":
    case "priority":
      return false;
  }
}
