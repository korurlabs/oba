import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { Evidence, Risk } from "../schemas";

// The client is replaced by a recorder whose answer moves the version on by
// one, as the server does after every write, so the test sees which version
// each link step sends.
type Body = { version: number; [field: string]: unknown };
type Call = { url: string; body: Body };

const calls: Call[] = [];

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    put: async (url: string, body: Body) => {
      calls.push({ url, body });
      return { data: { success: true, data: { ...saved, version: body.version + 1 } } };
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const { linkRisk } = await import("./use-risks");
const { linkControls } = await import("./use-evidence");

// Only the id and the version matter to the link steps.
const saved = { id: "item-1", version: 0 };

beforeEach(() => {
  calls.length = 0;
});

describe("link steps", () => {
  test("a risk at version 0 sends 0 with its first link and the answered version after", async () => {
    const result = await linkRisk(saved as Risk, {
      requirementIds: ["q-1"],
      vulnerabilityIds: [],
    });
    expect(calls.map((call) => [call.url, call.body.version])).toEqual([
      ["/kazan/compliance/risks/item-1/requirements", 0],
      ["/kazan/compliance/risks/item-1/vulnerabilities", 1],
    ]);
    expect(calls[0]?.body).toHaveProperty("version", 0);
    expect(result).toEqual({ risk: { ...saved, version: 2 } as Risk, linkError: null });
  });

  test("evidence at version 0 sends 0 with its controls", async () => {
    const result = await linkControls(saved as Evidence, []);
    expect(calls).toEqual([
      { url: "/kazan/compliance/evidence/item-1/controls", body: { controlIds: [], version: 0 } },
    ]);
    expect(result.evidence.version).toBe(1);
  });
});
