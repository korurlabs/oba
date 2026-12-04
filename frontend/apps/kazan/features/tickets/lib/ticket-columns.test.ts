import { describe, expect, test } from "bun:test";
import {
  CROSS_BOARD_TICKET_COLUMNS_HIDDEN_BY_DEFAULT,
  withTicketColumnDefaults,
  withoutTicketColumnDefaults,
} from "./ticket-columns";

describe("withTicketColumnDefaults", () => {
  test("hides the columns a layout does not name", () => {
    expect(withTicketColumnDefaults({ type: false })).toMatchObject({
      type: false,
      sprint: false,
      backlog: false,
      weight: false,
    });
  });

  test("keeps the user's choice for a column hidden by default", () => {
    const visibility = withTicketColumnDefaults({ sprint: true, weight: true });
    expect(visibility.sprint).toBe(true);
    expect(visibility.weight).toBe(true);
    expect(visibility.backlog).toBe(false);
  });

  test("shows Sprint and Backlog on cross-board tables", () => {
    const visibility = withTicketColumnDefaults({}, CROSS_BOARD_TICKET_COLUMNS_HIDDEN_BY_DEFAULT);
    expect(visibility.sprint).toBeUndefined();
    expect(visibility.backlog).toBeUndefined();
    expect(visibility.weight).toBe(false);
  });
});

describe("withoutTicketColumnDefaults", () => {
  test("leaves out the columns hidden only by the saving table's default", () => {
    const saved = withoutTicketColumnDefaults({
      type: false,
      sprint: false,
      backlog: false,
      weight: false,
      missionRank: true,
    });
    expect(saved).toEqual({ type: false, missionRank: true });
  });

  test("a default saved on a board leaves Sprint and Backlog on the cross-board tables", () => {
    const saved = withoutTicketColumnDefaults(withTicketColumnDefaults({ type: false }));
    const crossBoard = withTicketColumnDefaults(
      saved,
      CROSS_BOARD_TICKET_COLUMNS_HIDDEN_BY_DEFAULT
    );
    expect(crossBoard.sprint).toBeUndefined();
    expect(crossBoard.backlog).toBeUndefined();
    expect(crossBoard.weight).toBe(false);
  });

  test("keeps a column the user turned on", () => {
    expect(withoutTicketColumnDefaults({ sprint: true, weight: true })).toEqual({
      sprint: true,
      weight: true,
    });
  });
});
