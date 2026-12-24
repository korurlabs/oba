import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";

// React Query and the session are replaced: `useMutation` hands its options
// back, so the test runs `onError` the way React Query does after a refusal.
type MutationOptions = { onError: (error: Error) => void };

const toasts: string[] = [];

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIntl = { ...(await import("next-intl")) };
const actualSonner = { ...(await import("sonner")) };
const actualAuth = { ...(await import("next-auth/react")) };

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQueryClient: () => ({}),
  useMutation: (options: unknown) => options,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("next-auth/react", () => ({
  ...actualAuth,
  useSession: () => ({ update: async () => null }),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: () => {},
    error: (message: string) => void toasts.push(message),
  },
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("next-intl", () => actualIntl);
  mock.module("next-auth/react", () => actualAuth);
  mock.module("sonner", () => actualSonner);
});

const { useDecideInvitation } = await import("./use-pending-invitations");

function build(): MutationOptions {
  let result: unknown;
  function Probe() {
    result = useDecideInvitation();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return result as MutationOptions;
}

beforeEach(() => {
  toasts.length = 0;
});

describe("useDecideInvitation errors", () => {
  test("the three e-mail policy codes show their own message", () => {
    for (const code of ["ORG_VAL_004", "ORG_VAL_005", "ORG_VAL_006"]) {
      build().onError(new ApiError("server text", { status: 422, code }));
    }

    expect(toasts).toEqual([
      "emailPolicyRefusals.ORG_VAL_004",
      "emailPolicyRefusals.ORG_VAL_005",
      "emailPolicyRefusals.ORG_VAL_006",
    ]);
  });

  test("another API error shows the server message", () => {
    build().onError(new ApiError("Not found", { status: 404, code: "INV_NOT_001" }));

    expect(toasts).toEqual(["Not found"]);
  });

  test("an error without a message falls back to the generic text", () => {
    build().onError(new Error(""));

    expect(toasts).toEqual(["decisionError"]);
  });
});
