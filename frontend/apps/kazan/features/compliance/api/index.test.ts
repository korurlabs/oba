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
      sortBy: "sortOrder",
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
        { frameworkKey: "ISO27001:2022", sortBy: "sortOrder", sortDirection: "asc" },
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
