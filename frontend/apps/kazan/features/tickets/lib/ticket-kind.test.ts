import { describe, expect, test } from "bun:test";
import { TicketTypeSchema, type TicketDetailResponse } from "../schemas";
import {
  GENERIC_TICKET_TYPES,
  TICKET_KIND_TYPE,
  isTicketKind,
  ticketHoldsField,
  ticketKindOf,
  ticketKindShowsField,
  type TicketFormFieldName,
  type TicketKind,
} from "./ticket-kind";

const ALL_FIELDS: TicketFormFieldName[] = [
  "board",
  "status",
  "placement",
  "assignees",
  "reviewers",
  "priority",
  "playbook",
  "project",
  "labels",
  "parent",
  "drill",
  "expiration",
  "milestone",
  "control",
  "vulnerability",
  "dueDate",
  "weight",
  "missionRank",
  "progress",
];

function sorted(fields: TicketFormFieldName[]): TicketFormFieldName[] {
  return [...fields].sort();
}

function shownFields(kind: TicketKind | null, mode: "create" | "edit"): TicketFormFieldName[] {
  return ALL_FIELDS.filter((field) => ticketKindShowsField(kind, mode, field));
}

describe("ticketKindOf", () => {
  test("names the kind of a drill, an incident and an expiration", () => {
    expect(ticketKindOf("DRILL")).toBe("drill");
    expect(ticketKindOf("INCIDENT")).toBe("incident");
    expect(ticketKindOf("EXPIRATION")).toBe("expiration");
  });

  test("leaves every other type generic", () => {
    for (const type of GENERIC_TICKET_TYPES) expect(ticketKindOf(type)).toBeNull();
    expect(ticketKindOf(undefined)).toBeNull();
  });

  test("round-trips with the type of each kind", () => {
    expect(ticketKindOf(TICKET_KIND_TYPE.drill)).toBe("drill");
    expect(ticketKindOf(TICKET_KIND_TYPE.incident)).toBe("incident");
    expect(ticketKindOf(TICKET_KIND_TYPE.expiration)).toBe("expiration");
  });
});

describe("isTicketKind", () => {
  test("accepts the three kinds only", () => {
    expect(isTicketKind("drill")).toBe(true);
    expect(isTicketKind("incident")).toBe(true);
    expect(isTicketKind("expiration")).toBe(true);
    expect(isTicketKind("EXPIRATION")).toBe(false);
    expect(isTicketKind("DRILL")).toBe(false);
    expect(isTicketKind("bug")).toBe(false);
    expect(isTicketKind("")).toBe(false);
    expect(isTicketKind(null)).toBe(false);
  });
});

describe("GENERIC_TICKET_TYPES", () => {
  test("is every type but DRILL, INCIDENT and EXPIRATION", () => {
    expect(GENERIC_TICKET_TYPES).not.toContain("DRILL");
    expect(GENERIC_TICKET_TYPES).not.toContain("INCIDENT");
    expect(GENERIC_TICKET_TYPES).not.toContain("EXPIRATION");
    expect(GENERIC_TICKET_TYPES).toHaveLength(TicketTypeSchema.options.length - 3);
  });
});

describe("ticketKindShowsField", () => {
  test("a generic ticket shows every field in both modes", () => {
    expect(shownFields(null, "create")).toEqual(ALL_FIELDS);
    expect(shownFields(null, "edit")).toEqual(ALL_FIELDS);
  });

  test("a new drill shows what a drill is planned with", () => {
    expect(sorted(shownFields("drill", "create"))).toEqual(
      sorted(["assignees", "board", "control", "drill", "dueDate", "priority", "reviewers"])
    );
  });

  test("an existing drill adds its status, placement and labels", () => {
    expect(sorted(shownFields("drill", "edit"))).toEqual(
      sorted([
        "assignees",
        "board",
        "control",
        "drill",
        "dueDate",
        "labels",
        "placement",
        "priority",
        "reviewers",
        "status",
      ])
    );
  });

  test("a new incident shows only what declaring one needs", () => {
    expect(sorted(shownFields("incident", "create"))).toEqual(
      sorted(["assignees", "board", "playbook", "priority"])
    );
  });

  test("an existing incident adds what is filled in while it is worked on", () => {
    expect(sorted(shownFields("incident", "edit"))).toEqual(
      sorted([
        "assignees",
        "board",
        "control",
        "dueDate",
        "labels",
        "placement",
        "playbook",
        "priority",
        "reviewers",
        "status",
        "vulnerability",
      ])
    );
  });

  test("a new expiration shows what it runs out on, who renews it and who is reminded", () => {
    expect(sorted(shownFields("expiration", "create"))).toEqual(
      sorted(["assignees", "board", "expiration", "priority", "reviewers"])
    );
  });

  test("an existing expiration adds its status, placement, labels and control", () => {
    expect(sorted(shownFields("expiration", "edit"))).toEqual(
      sorted([
        "assignees",
        "board",
        "control",
        "expiration",
        "labels",
        "placement",
        "priority",
        "reviewers",
        "status",
      ])
    );
  });

  test("a drill and an incident never show the expiration section, nor an expiration theirs", () => {
    expect(ticketKindShowsField("drill", "edit", "expiration")).toBe(false);
    expect(ticketKindShowsField("incident", "create", "expiration")).toBe(false);
    expect(ticketKindShowsField("expiration", "edit", "drill")).toBe(false);
    expect(ticketKindShowsField("expiration", "create", "dueDate")).toBe(false);
  });

  test("an existing ticket shows a left-out field that holds a value", () => {
    expect(ticketKindShowsField("drill", "edit", "milestone")).toBe(false);
    expect(ticketKindShowsField("drill", "edit", "milestone", true)).toBe(true);
    expect(ticketKindShowsField("incident", "edit", "weight", true)).toBe(true);
  });

  test("a new ticket never shows a left-out field, whatever it holds", () => {
    expect(ticketKindShowsField("drill", "create", "missionRank", true)).toBe(false);
    expect(ticketKindShowsField("incident", "create", "reviewers", true)).toBe(false);
  });
});

describe("ticketHoldsField", () => {
  const plain = {
    percentage: 0,
    weight: 1,
    missionRank: "M",
  } as TicketDetailResponse;

  test("a ticket at a new ticket's defaults holds nothing a kind leaves out", () => {
    for (const field of ALL_FIELDS) expect(ticketHoldsField(plain, field)).toBe(false);
    expect(ticketHoldsField(null, "weight")).toBe(false);
  });

  test("a value of its own counts", () => {
    const held = {
      ...plain,
      weight: 3,
      missionRank: "L",
      percentage: 40,
      milestone: { id: "m-1" },
      project: { id: "p-1" },
      parentTicketId: "t-2",
      labels: [{ id: "l-1" }],
      reviewers: [{ userId: "u-1" }],
      dueDate: "2027-01-01T00:00:00Z",
      expiration: { type: "DOMAIN", expiresAt: "2027-03-15T14:59:59.999Z", firstReminderDays: 90 },
    } as unknown as TicketDetailResponse;
    for (const field of [
      "weight",
      "missionRank",
      "progress",
      "milestone",
      "project",
      "parent",
      "labels",
      "reviewers",
      "dueDate",
      "expiration",
    ] as const) {
      expect(ticketHoldsField(held, field)).toBe(true);
    }
  });
});
