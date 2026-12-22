import { describe, expect, test } from "bun:test";

import { inboxBadgeText } from "./badge-text";

describe("inboxBadgeText", () => {
  test.each([
    [0, null],
    [1, "1"],
    [99, "99"],
    [100, "99+"],
  ])("shows %i as %p", (count, text) => {
    expect(inboxBadgeText(count)).toBe(text);
  });
});
