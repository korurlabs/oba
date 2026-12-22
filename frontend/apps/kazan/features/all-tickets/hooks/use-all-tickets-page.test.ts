import { describe, expect, test } from "bun:test";
import { PINNED_TICKET_TYPE, ticketListSort } from "./use-all-tickets-page";

describe("PINNED_TICKET_TYPE", () => {
  test("pins the Drills register to DRILL tickets and Incidents to INCIDENT tickets", () => {
    expect(PINNED_TICKET_TYPE.drills).toBe("DRILL");
    expect(PINNED_TICKET_TYPE.incidents).toBe("INCIDENT");
  });

  test("pins the Expirations page to EXPIRATION tickets", () => {
    expect(PINNED_TICKET_TYPE.expirations).toBe("EXPIRATION");
  });

  test("leaves the plain ticket list unpinned", () => {
    expect(PINNED_TICKET_TYPE.tickets).toBeUndefined();
  });
});

describe("ticketListSort", () => {
  const noSort = { sortBy: null, sortDirection: null };

  test("asks for the soonest expiry first on Expirations when the URL names no sort", () => {
    expect(ticketListSort("expirations", noSort)).toEqual({
      sortBy: "expiration.expiresAt",
      sortDirection: "asc",
    });
  });

  test("keeps a sort the URL names on Expirations", () => {
    expect(ticketListSort("expirations", { sortBy: "createdAt", sortDirection: "desc" })).toEqual({
      sortBy: "createdAt",
      sortDirection: "desc",
    });
  });

  test("fills only the part of the sort the URL leaves out", () => {
    expect(ticketListSort("expirations", { sortBy: "priority", sortDirection: null })).toEqual({
      sortBy: "priority",
      sortDirection: "asc",
    });
  });

  test("keeps the board order on the other pages", () => {
    for (const variant of ["tickets", "incidents", "drills"] as const) {
      expect(ticketListSort(variant, noSort)).toEqual({
        sortBy: "displayOrder",
        sortDirection: "asc",
      });
    }
  });
});
