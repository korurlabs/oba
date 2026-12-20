import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import { APPLE_CONNECTION_KEYS } from "./query-keys";

// Each hook is rendered once with React Query replaced by a recorder, as in
// the Azure hook tests. The API calls and the file save are recorders too, so
// the test reads what a download saves, which caches a write refreshes and
// which toast the user sees.
type Key = readonly unknown[];
type MutationOptions = {
  mutationFn: (variables: never) => Promise<unknown>;
  onSuccess: (data: unknown, variables: never) => unknown;
  onError: (error: Error, variables: never) => unknown;
};
type QueryOptions = { queryKey: Key; enabled: boolean };

const invalidated: Key[] = [];
const toasts: { kind: string; message: string }[] = [];
const saved: { name: string; content: string; type: string }[] = [];
const uploads: { organizationId: string; connectionId: string; file: File }[] = [];

const queryClient = {
  invalidateQueries: ({ queryKey }: { queryKey: Key }) => {
    invalidated.push(queryKey);
    return Promise.resolve();
  },
};

const PEM = "-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----\n";

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIntl = { ...(await import("next-intl")) };
const actualSonner = { ...(await import("sonner")) };
const actualApi = { ...(await import("../api")) };
const actualSaveFile = { ...(await import("../lib/save-file")) };

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQueryClient: () => queryClient,
  useQuery: (options: unknown) => options,
  useMutation: (options: MutationOptions) => options,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
mock.module("../api", () => ({
  ...actualApi,
  getAbmCertificate: async () => PEM,
  uploadAbmToken: async (organizationId: string, connectionId: string, file: File) => {
    uploads.push({ organizationId, connectionId, file });
    return { success: true, data: null };
  },
}));
mock.module("../lib/save-file", () => ({
  ...actualSaveFile,
  saveTextFile: (name: string, content: string, type: string) =>
    saved.push({ name, content, type }),
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("next-intl", () => actualIntl);
  mock.module("sonner", () => actualSonner);
  mock.module("../api", () => actualApi);
  mock.module("../lib/save-file", () => actualSaveFile);
});

const hooks = await import("./use-apple-connections");

const ORG = "org-1";
const LIST = APPLE_CONNECTION_KEYS.list(ORG);
const exists = new ApiError("Exists", { status: 409, code: "APL_STA_001" });
const notFound = new ApiError("Not found", { status: 404, code: "APL_NOT_001" });
const unreadable = new ApiError("Unreadable", { status: 400, code: "APL_API_005" });
const refused = new ApiError("Refused", { status: 502, code: "APL_UPS_002" });
const tooLarge = new ApiError("Too large", { status: 413, code: "GEN_API_008" });
const forbidden = new ApiError("Insufficient role", { status: 403, code: "ORG_SEC_003" });

function build<T>(hook: () => unknown): T {
  let result: unknown;
  function Probe() {
    result = hook();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return result as T;
}

beforeEach(() => {
  invalidated.length = 0;
  toasts.length = 0;
  saved.length = 0;
  uploads.length = 0;
});

describe("Apple connection query", () => {
  test("the list is keyed by the organization and waits for it", () => {
    expect(build<QueryOptions>(() => hooks.useAppleConnections(ORG))).toMatchObject({
      queryKey: LIST,
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useAppleConnections(null)).enabled).toBe(false);
  });
});

describe("create step", () => {
  test("a created connection refreshes the list and says so", async () => {
    await build<MutationOptions>(() => hooks.useCreateAppleConnection(ORG)).onSuccess(
      undefined,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "success", message: "createSuccess" }]);
    expect(invalidated).toEqual([LIST]);
  });

  test("a connection another admin created first is explained and loaded", async () => {
    await build<MutationOptions>(() => hooks.useCreateAppleConnection(ORG)).onError(
      exists,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "errors.APL_STA_001" }]);
    expect(invalidated).toEqual([LIST]);
  });

  test("any other refusal shows the client's message and refreshes nothing", async () => {
    await build<MutationOptions>(() => hooks.useCreateAppleConnection(ORG)).onError(
      forbidden,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "Insufficient role" }]);
    expect(invalidated).toEqual([]);
  });
});

describe("Apple Business step: certificate download", () => {
  test("saves the PEM under the API's file name", async () => {
    await build<MutationOptions>(() => hooks.useDownloadAbmCertificate(ORG)).mutationFn(
      "c-1" as never
    );

    expect(saved).toEqual([
      { name: "ulak-apple-business-certificate.pem", content: PEM, type: "application/x-pem-file" },
    ]);
  });

  test("a failed download is shown, and a gone connection reloads the list", async () => {
    const original = console.error;
    console.error = () => undefined;
    try {
      const download = build<MutationOptions>(() => hooks.useDownloadAbmCertificate(ORG));
      await download.onError(new Error(""), "c-1" as never);
      await download.onError(notFound, "c-1" as never);
    } finally {
      console.error = original;
    }

    expect(toasts).toEqual([
      { kind: "error", message: "downloadError" },
      { kind: "error", message: "errors.APL_NOT_001" },
    ]);
    expect(invalidated).toEqual([LIST]);
  });
});

describe("Apple Business step: server token upload", () => {
  test("sends the chosen file for the connection", async () => {
    const file = new File(["token"], "server-token.p7m");

    await build<MutationOptions>(() => hooks.useUploadAbmToken(ORG)).mutationFn({
      connectionId: "c-1",
      file,
    } as never);

    expect(uploads).toEqual([{ organizationId: ORG, connectionId: "c-1", file }]);
  });

  test("an accepted token refreshes the list and says so", async () => {
    await build<MutationOptions>(() => hooks.useUploadAbmToken(ORG)).onSuccess(
      undefined,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "success", message: "uploadSuccess" }]);
    expect(invalidated).toEqual([LIST]);
  });

  test("each refusal of the token is explained in words", async () => {
    const upload = build<MutationOptions>(() => hooks.useUploadAbmToken(ORG));
    for (const error of [unreadable, refused, tooLarge]) {
      await upload.onError(error, undefined as never);
    }

    expect(toasts).toEqual([
      { kind: "error", message: "errors.APL_API_005" },
      { kind: "error", message: "errors.APL_UPS_002" },
      { kind: "error", message: "errors.GEN_API_008" },
    ]);
    expect(invalidated).toEqual([]);
  });

  test("an error without a message falls back to the step's sentence", async () => {
    await build<MutationOptions>(() => hooks.useUploadAbmToken(ORG)).onError(
      new Error(""),
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "uploadError" }]);
  });
});
