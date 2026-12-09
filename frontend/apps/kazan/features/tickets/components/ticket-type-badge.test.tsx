import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { TicketTypeBadge } from "./ticket-type-badge";

describe("TicketTypeBadge", () => {
  test("marks a DRILL with a solid chip, as an INCIDENT is marked", () => {
    const drill = renderToStaticMarkup(<TicketTypeBadge type="DRILL" />);
    expect(drill).toContain(">DRILL<");
    expect(drill).toContain("bg-amber-500");
    expect(renderToStaticMarkup(<TicketTypeBadge type="INCIDENT" />)).toContain("bg-red-600");
  });

  test("leaves a calm type unmarked", () => {
    expect(renderToStaticMarkup(<TicketTypeBadge type="FEATURE" />)).not.toContain("bg-");
  });
});
