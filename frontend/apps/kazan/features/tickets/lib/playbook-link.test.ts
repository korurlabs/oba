import { describe, expect, test } from "bun:test";
import { TICKET_NO_PLAYBOOK_VALUE, TicketType } from "../schemas";
import { playbookIdForCreate, playbookLinkUpdate } from "./playbook-link";

describe("playbookIdForCreate", () => {
  test("an incident is created with its chosen playbook", () => {
    expect(playbookIdForCreate(TicketType.INCIDENT, "pb-1")).toEqual({ playbookId: "pb-1" });
  });

  test("no playbook, or nothing chosen, sends none", () => {
    expect(playbookIdForCreate(TicketType.INCIDENT, TICKET_NO_PLAYBOOK_VALUE)).toEqual({});
    expect(playbookIdForCreate(TicketType.INCIDENT, undefined)).toEqual({});
  });

  test("a ticket of another type never sends a playbook the server would refuse", () => {
    expect(playbookIdForCreate(TicketType.BUG, "pb-1")).toEqual({});
    expect(playbookIdForCreate(TicketType.DRILL, "pb-1")).toEqual({});
  });
});

describe("playbookLinkUpdate", () => {
  test("a changed playbook is sent", () => {
    expect(playbookLinkUpdate(TicketType.INCIDENT, "pb-2", "pb-1")).toEqual({ playbookId: "pb-2" });
    expect(playbookLinkUpdate(TicketType.INCIDENT, "pb-2", null)).toEqual({ playbookId: "pb-2" });
  });

  test("an unchanged playbook is left alone", () => {
    expect(playbookLinkUpdate(TicketType.INCIDENT, "pb-1", "pb-1")).toEqual({});
    expect(playbookLinkUpdate(TicketType.INCIDENT, undefined, "pb-1")).toEqual({});
  });

  test("no playbook clears a stored one and sends nothing without one", () => {
    expect(playbookLinkUpdate(TicketType.INCIDENT, TICKET_NO_PLAYBOOK_VALUE, "pb-1")).toEqual({
      playbookId: null,
    });
    expect(playbookLinkUpdate(TicketType.INCIDENT, TICKET_NO_PLAYBOOK_VALUE, null)).toEqual({});
  });

  test("a ticket of another type sends a null playbook, the only value the server accepts", () => {
    expect(playbookLinkUpdate(TicketType.FEATURE, "pb-2", "pb-1")).toEqual({ playbookId: null });
    expect(playbookLinkUpdate(TicketType.FEATURE, TICKET_NO_PLAYBOOK_VALUE, null)).toEqual({
      playbookId: null,
    });
  });
});
