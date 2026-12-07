import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The client is replaced by a recorder, so the test reads the path, the
// query and the body of each call.
type Call = {
  method: string;
  url: string;
  body?: unknown;
  config?: { params?: Record<string, unknown> };
};

const calls: Call[] = [];
const reply = { data: { success: true, data: null } };

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: Call["config"]) => {
      calls.push({ method: "GET", url, config });
      return reply;
    },
    put: async (url: string, body?: unknown, config?: Call["config"]) => {
      calls.push({ method: "PUT", url, body, config });
      return reply;
    },
    post: async (url: string, body?: unknown, config?: Call["config"]) => {
      calls.push({ method: "POST", url, body, config });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const api = await import("./index");

beforeEach(() => {
  calls.length = 0;
});

describe("Statement of Applicability API", () => {
  test("reads the framework through the exact key filter, never a by-key path", async () => {
    await api.listFrameworks({ key: "ISO27001:2022" });
    expect(calls).toEqual([
      {
        method: "GET",
        url: "/kazan/compliance/frameworks",
        config: { params: { key: "ISO27001:2022" } },
      },
    ]);
  });

  test("sends the requirement filters and sort as query parameters, leaving empty ones out", async () => {
    await api.listRequirements({
      frameworkKey: "ISO27001:2022",
      search: "backup",
      applicable: false,
      sortBy: "title",
      sortDirection: "desc",
    });
    await api.listRequirements({
      frameworkKey: "ISO27001:2022",
      sortBy: "code",
      sortDirection: "asc",
    });
    expect(calls.map((call) => [call.method, call.url, call.config?.params])).toEqual([
      [
        "GET",
        "/kazan/compliance/requirements",
        {
          frameworkKey: "ISO27001:2022",
          search: "backup",
          applicable: false,
          sortBy: "title",
          sortDirection: "desc",
        },
      ],
      [
        "GET",
        "/kazan/compliance/requirements",
        { frameworkKey: "ISO27001:2022", sortBy: "code", sortDirection: "asc" },
      ],
    ]);
  });

  test("puts the applicability on the requirement", async () => {
    await api.setRequirementApplicability("r-1", {
      applicable: false,
      justification: "No offices",
    });
    expect(calls).toEqual([
      {
        method: "PUT",
        url: "/kazan/compliance/requirements/r-1/applicability",
        body: { applicable: false, justification: "No offices" },
        config: undefined,
      },
    ]);
  });
});

describe("control writes", () => {
  const fields = { name: "MFA", expected: "MFA everywhere", weight: 10 };
  const links = { requirementIds: ["r-1", "r-2"], assetIds: ["a-1"] };

  test("reads one control from its detail path", async () => {
    await api.getControl("c-1");
    expect(calls).toEqual([
      { method: "GET", url: "/kazan/compliance/controls/c-1", config: undefined },
    ]);
  });

  test("the edit sends the full requirement set next to the fields and the version", async () => {
    await api.updateControl("c-1", { ...fields, ...links, version: 3 });
    await api.updateControl("c-1", { ...fields, requirementIds: [], assetIds: [], version: 4 });
    expect(calls.map((call) => [call.method, call.url, call.body])).toEqual([
      ["PUT", "/kazan/compliance/controls/c-1", { ...fields, ...links, version: 3 }],
      [
        "PUT",
        "/kazan/compliance/controls/c-1",
        { ...fields, requirementIds: [], assetIds: [], version: 4 },
      ],
    ]);
  });

  test("every write to an existing control sends the version it was based on", async () => {
    await api.updateControl("c-1", { ...fields, ...links, version: 3 });
    await api.setControlOutcome("c-1", { outcome: "PASS", version: 4 });
    await api.setControlStatus("c-1", { status: "DONE", version: 5 });
    expect(calls.map((call) => [call.method, call.url, call.body])).toEqual([
      ["PUT", "/kazan/compliance/controls/c-1", { ...fields, ...links, version: 3 }],
      ["PUT", "/kazan/compliance/controls/c-1/outcome", { outcome: "PASS", version: 4 }],
      ["PUT", "/kazan/compliance/controls/c-1/status", { status: "DONE", version: 5 }],
    ]);
  });

  test("a control at version 0 still sends the version key", async () => {
    await api.updateControl("c-1", { ...fields, ...links, version: 0 });
    await api.setControlOutcome("c-1", { outcome: "PASS", version: 0 });
    await api.setControlStatus("c-1", { status: "DONE", version: 0 });
    for (const call of calls) expect(call.body).toHaveProperty("version", 0);
    expect(calls).toHaveLength(3);
  });

  test("create sends no version", async () => {
    await api.createControl(fields);
    expect(calls).toEqual([
      { method: "POST", url: "/kazan/compliance/controls", body: fields, config: undefined },
    ]);
  });
});
