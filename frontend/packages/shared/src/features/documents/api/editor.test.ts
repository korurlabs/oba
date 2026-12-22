import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The client is replaced by a recorder that answers with `reply`, so the test
// reads the path and query of the call and what the function makes of the answer.
type Call = { url: string; config?: { params?: Record<string, unknown> } };

const calls: Call[] = [];
let reply: { data: unknown };

const actualClient = { ...(await import("../../../api/client")) };

mock.module("../../../api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: Call["config"]) => {
      calls.push({ url, config });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("../../../api/client", () => actualClient);
});

const { getDocumentEditor } = await import("./index");

const EDITOR = {
  documentServerUrl: "https://otak.korur.com/office",
  config: { document: { fileType: "docx", key: "k-1" }, documentType: "word", token: "jwt" },
};

beforeEach(() => {
  calls.length = 0;
  reply = { data: { success: true, message: "ok", data: EDITOR } };
});

describe("getDocumentEditor", () => {
  test.each([["EDIT" as const], ["VIEW" as const]])(
    "asks the editor path with the mode %s in upper case",
    async (mode) => {
      await getDocumentEditor("doc-1", mode);
      expect(calls).toEqual([{ url: "/documents/doc-1/editor", config: { params: { mode } } }]);
    }
  );

  test("returns the envelope with the config unchanged", async () => {
    const response = await getDocumentEditor("doc-1", "EDIT");
    expect(response).toEqual({ success: true, message: "ok", data: EDITOR });
  });

  test("refuses an answer whose editor address is not http or https", async () => {
    reply = {
      data: { success: true, data: { ...EDITOR, documentServerUrl: "javascript:alert(1)" } },
    };
    await expect(getDocumentEditor("doc-1", "EDIT")).rejects.toThrow();
  });
});
