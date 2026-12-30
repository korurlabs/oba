import { describe, expect, test } from "bun:test";

import { skillsTicketRunsUrl } from "./skills-runs-link";

const SKILLS = "https://skills.example.test";

describe("skillsTicketRunsUrl", () => {
  /**
   * A ticket with a person and an agent among its assignees links to its runs page in Skills, under its board.
   */
  test("links a ticket with an agent assignee to its runs in Skills", () => {
    const ticket = {
      id: "ticket-1",
      board: { id: "board-1" },
      assignees: [{ kind: "HUMAN" as const }, { kind: "AGENT" as const }],
    };
    expect(skillsTicketRunsUrl(SKILLS, ticket)).toBe(
      "https://skills.example.test/runs/boards/board-1/tickets/ticket-1"
    );
  });

  /**
   * A ticket assigned only to people, or to an assignee of no known kind, has no Skills link.
   */
  test("gives no link to a ticket whose assignees are all people", () => {
    const ticket = {
      id: "ticket-1",
      board: { id: "board-1" },
      assignees: [{ kind: "HUMAN" as const }, {}],
    };
    expect(skillsTicketRunsUrl(SKILLS, ticket)).toBeNull();
  });

  /**
   * A ticket whose assignees are null or missing has no Skills link.
   */
  test("gives no link to a ticket without assignees", () => {
    expect(
      skillsTicketRunsUrl(SKILLS, { id: "ticket-1", board: { id: "board-1" }, assignees: null })
    ).toBeNull();
    expect(skillsTicketRunsUrl(SKILLS, { id: "ticket-1", board: { id: "board-1" } })).toBeNull();
  });

  /**
   * A ticket an agent ran on keeps its Skills link after the agent is unassigned, so its runs stay reachable.
   */
  test("links an unassigned ticket with earlier runs to its runs in Skills", () => {
    const ticket = { id: "ticket-1", board: { id: "board-1" }, assignees: [], hasAgentRuns: true };
    expect(skillsTicketRunsUrl(SKILLS, ticket)).toBe(
      "https://skills.example.test/runs/boards/board-1/tickets/ticket-1"
    );
  });

  /**
   * An unassigned ticket no agent ran on has no Skills link.
   */
  test("gives no link to an unassigned ticket without runs", () => {
    const ticket = { id: "ticket-1", board: { id: "board-1" }, assignees: [], hasAgentRuns: false };
    expect(skillsTicketRunsUrl(SKILLS, ticket)).toBeNull();
  });

  /**
   * A ticket without a board has no Skills link, because Skills needs the board to find the ticket.
   */
  test("gives no link to a ticket without a board, which Skills needs to find it", () => {
    const ticket = { id: "ticket-1", board: null, assignees: [{ kind: "AGENT" as const }] };
    expect(skillsTicketRunsUrl(SKILLS, ticket)).toBeNull();
  });
});
