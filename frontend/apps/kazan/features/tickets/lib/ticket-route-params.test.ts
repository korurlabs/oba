import { describe, expect, test } from "bun:test";
import { TICKET_ROUTE_PARAM, parseTicketRouteParams } from "./ticket-route-params";

function kindOf(params: Record<string, string>) {
  return parseTicketRouteParams(params).createTarget.kind;
}

describe("parseTicketRouteParams kind", () => {
  test("keeps a drill and an incident", () => {
    expect(kindOf({ [TICKET_ROUTE_PARAM.kind]: "drill" })).toBe("drill");
    expect(kindOf({ [TICKET_ROUTE_PARAM.kind]: "incident" })).toBe("incident");
  });

  test("drops any other value, so the generic form opens", () => {
    expect(kindOf({ [TICKET_ROUTE_PARAM.kind]: "bug" })).toBeNull();
    expect(kindOf({ [TICKET_ROUTE_PARAM.kind]: "DRILL" })).toBeNull();
    expect(kindOf({ [TICKET_ROUTE_PARAM.kind]: "" })).toBeNull();
    expect(kindOf({})).toBeNull();
  });

  test("drops the kind of a sub-ticket", () => {
    expect(
      kindOf({ [TICKET_ROUTE_PARAM.kind]: "drill", [TICKET_ROUTE_PARAM.parent]: "OPS-12" })
    ).toBeNull();
  });

  test("leaves the other create params as they were", () => {
    const { createTarget } = parseTicketRouteParams({
      [TICKET_ROUTE_PARAM.kind]: "incident",
      [TICKET_ROUTE_PARAM.board]: "ops",
      [TICKET_ROUTE_PARAM.status]: "IN_PROGRESS",
      [TICKET_ROUTE_PARAM.backlog]: "1",
    });
    expect(createTarget).toEqual({
      boardSlug: "ops",
      sprintSlug: null,
      backlog: true,
      parentKey: null,
      initialStatus: "IN_PROGRESS",
      kind: "incident",
    });
  });
});
