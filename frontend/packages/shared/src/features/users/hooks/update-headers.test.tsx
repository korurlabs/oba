import { afterAll, beforeEach, expect, mock, spyOn, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { setUserUpdateHeaders } from "../api/update-headers";

// `fetch` and the two reads of the session are stand-ins; the hooks and the users API are real.
const actualSession = { ...(await import("../../../libs/auth/client-session")) };
const actualNextAuth = { ...(await import("next-auth/react")) };
mock.module("next-auth/react", () => ({ ...actualNextAuth, useSession: () => ({ data: null }) }));
mock.module("../../../libs/auth/client-session", () => ({
  ...actualSession,
  getClientSession: async () => {
    // While the session is read, the page changes to another user.
    setUserUpdateHeaders({ "x-user": "second" });
    return { accessToken: "t" };
  },
}));

let puts: Headers[] = [];
const fetches = spyOn(globalThis, "fetch").mockImplementation((async (
  _url: string,
  init: RequestInit = {}
) => {
  if (init.method === "PUT") puts.push(new Headers(init.headers));
  return Response.json({ success: true, data: { id: "u1", userPreferences: {} } });
}) as unknown as typeof fetch);

afterAll(() => {
  fetches.mockRestore();
  mock.module("next-auth/react", () => actualNextAuth);
  mock.module("../../../libs/auth/client-session", () => actualSession);
  setUserUpdateHeaders({});
});
beforeEach(() => {
  puts = [];
});

const { useUpdateMe } = await import("./use-update-me");
const { useUpdateUserPreferences } = await import("./use-update-user-preferences");

test.each([
  ["a preference", () => useUpdateUserPreferences().mutateAsync((current) => current)],
  ["the organization", () => useUpdateMe().mutateAsync({ defaultOrganizationId: "org-2" })],
])("saving %s sends the headers of the user who asked for it", async (_name, save) => {
  setUserUpdateHeaders({ "x-user": "first" });
  let saved: Promise<unknown> | undefined;
  function Probe() {
    saved = save();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <Probe />
    </QueryClientProvider>
  );
  await saved;
  expect(puts.map((headers) => headers.get("x-user"))).toEqual(["first"]);
  expect(puts[0]!.get("authorization")).toBe("Bearer t");
});
