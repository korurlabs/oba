import { describe, expect, test } from "bun:test";

import { kayaTicketRunsUrl } from "./kaya-runs-link";

const KAYA = "https://kaya.example.test";

describe("kayaTicketRunsUrl", () => {
  /**
   * A ticket with a person and an agent among its assignees links to its runs page in Kaya, under its board.
   */
  test("links a ticket with an agent assignee to its runs in Kaya", () => {
    const ticket = {
      id: "ticket-1",
      board: { id: "board-1" },
      assignees: [{ kind: "HUMAN" as const }, { kind: "AGENT" as const }],
    };
    expect(kayaTicketRunsUrl(KAYA, ticket)).toBe(
      "https://kaya.example.test/runs/boards/board-1/tickets/ticket-1"
    );
  });

  /**
   * A ticket assigned only to people, or to an assignee of no known kind, has no Kaya link.
   */
  test("gives no link to a ticket whose assignees are all people", () => {
    const ticket = {
      id: "ticket-1",
      board: { id: "board-1" },
      assignees: [{ kind: "HUMAN" as const }, {}],
    };
    expect(kayaTicketRunsUrl(KAYA, ticket)).toBeNull();
  });

  /**
   * A ticket whose assignees are null or missing has no Kaya link.
   */
  test("gives no link to a ticket without assignees", () => {
    expect(
      kayaTicketRunsUrl(KAYA, { id: "ticket-1", board: { id: "board-1" }, assignees: null })
    ).toBeNull();
    expect(kayaTicketRunsUrl(KAYA, { id: "ticket-1", board: { id: "board-1" } })).toBeNull();
  });

  /**
   * A ticket an agent ran on keeps its Kaya link after the agent is unassigned, so its runs stay reachable.
   */
  test("links an unassigned ticket with earlier runs to its runs in Kaya", () => {
    const ticket = { id: "ticket-1", board: { id: "board-1" }, assignees: [], hasAgentRuns: true };
    expect(kayaTicketRunsUrl(KAYA, ticket)).toBe(
      "https://kaya.example.test/runs/boards/board-1/tickets/ticket-1"
    );
  });

  /**
   * An unassigned ticket no agent ran on has no Kaya link.
   */
  test("gives no link to an unassigned ticket without runs", () => {
    const ticket = { id: "ticket-1", board: { id: "board-1" }, assignees: [], hasAgentRuns: false };
    expect(kayaTicketRunsUrl(KAYA, ticket)).toBeNull();
  });

  /**
   * A ticket without a board has no Kaya link, because Kaya needs the board to find the ticket.
   */
  test("gives no link to a ticket without a board, which Kaya needs to find it", () => {
    const ticket = { id: "ticket-1", board: null, assignees: [{ kind: "AGENT" as const }] };
    expect(kayaTicketRunsUrl(KAYA, ticket)).toBeNull();
  });
});
