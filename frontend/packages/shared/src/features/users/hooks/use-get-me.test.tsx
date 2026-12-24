import { afterAll, afterEach, beforeEach, expect, mock, spyOn, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderLive } from "../../../testing/live-render";
import { usersApi } from "../api";

let session: Record<string, unknown> | null;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualReact = { ...(await import("next-auth/react")) };
const actualSession = { ...(await import("../../../libs/auth/client-session")) };
mock.module("next-auth/react", () => ({
  ...actualReact,
  useSession: () => ({ data: session, status: "authenticated" }),
}));
mock.module("../../../libs/auth/client-session", () => ({
  ...actualSession,
  getClientSession: async () => session,
}));

const { useGetMe } = await import("./use-get-me");

const getMe = spyOn(usersApi, "getMe");
afterAll(() => {
  getMe.mockRestore();
  mock.module("next-auth/react", () => actualReact);
  mock.module("../../../libs/auth/client-session", () => actualSession);
});
beforeEach(() => {
  getMe.mockReset();
  getMe.mockResolvedValue({ success: true, data: { firstName: "Ada" } } as never);
});
afterEach(cleanup);

function Name() {
  return <p>{useGetMe().data?.data?.firstName ?? "unknown"}</p>;
}

async function shownName(): Promise<string> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <Name />
    </QueryClientProvider>
  );
  await screen.settle();
  return screen.text();
}

test("reads the user when the app keeps the access token on its server", async () => {
  session = { user: {}, tokenOnServer: true };
  expect(await shownName()).toBe("Ada");
  expect(getMe.mock.calls).toEqual([[undefined]]);
});

test("sends the token when the browser holds it", async () => {
  session = { user: {}, accessToken: "token" };
  expect(await shownName()).toBe("Ada");
  expect(getMe.mock.calls).toEqual([["token"]]);
});

test("asks nothing while there is no token anywhere", async () => {
  session = { user: {}, tokenOnServer: false };
  expect(await shownName()).toBe("unknown");
  expect(getMe).not.toHaveBeenCalled();
});
