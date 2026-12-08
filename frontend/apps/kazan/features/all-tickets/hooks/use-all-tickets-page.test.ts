import { describe, expect, test } from "bun:test";
import { PINNED_TICKET_TYPE } from "./use-all-tickets-page";

describe("PINNED_TICKET_TYPE", () => {
  test("pins the Disaster Drills register to DRILL tickets and Incidents to INCIDENT tickets", () => {
    expect(PINNED_TICKET_TYPE.drills).toBe("DRILL");
    expect(PINNED_TICKET_TYPE.incidents).toBe("INCIDENT");
  });

  test("leaves the plain ticket list unpinned", () => {
    expect(PINNED_TICKET_TYPE.tickets).toBeUndefined();
  });
});
