import { describe, expect, test } from "bun:test";

import { readSkyMenuState } from "./menu-state";

function state(values: Record<string, string>) {
  return readSkyMenuState({
    get: (name: string) => (name in values ? { value: values[name] ?? "" } : undefined),
  });
}

describe("readSkyMenuState", () => {
  test("has no width for a viewer who chose none", () => {
    expect(state({})).toEqual({ width: null });
  });

  test("reads the width the viewer chose", () => {
    expect(state({ sidebar_width: "320" })).toEqual({ width: 320 });
  });

  test("keeps the width within the widest limits and ignores one that is no number", () => {
    expect(state({ sidebar_width: "100" }).width).toBe(206);
    expect(state({ sidebar_width: "9000" }).width).toBe(480);
    expect(state({ sidebar_width: "wide" }).width).toBeNull();
    expect(state({ sidebar_width: "" }).width).toBeNull();
  });
});
