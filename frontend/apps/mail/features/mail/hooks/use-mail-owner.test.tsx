import { afterAll, afterEach, beforeEach, expect, mock, spyOn, test } from "bun:test";
import { AxiosError, type AxiosAdapter } from "axios";
import { api as sharedApi } from "@oba/shared/api/client";
import { markInboxRead } from "@oba/shared/features/inbox/api";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { useUpdateMe } from "@oba/shared/features/users/hooks/use-update-me";
import { press, renderMail, restore, toasts } from "../__tests__/harness";

// The account menu saves with fetch, beside Mail's own client.
let puts: (string | null)[] = [];
let refused = false;
const fetches = spyOn(globalThis, "fetch").mockImplementation((async (
  _url: string,
  { method, headers }: RequestInit = {}
) => {
  if (method === "PUT") {
    puts.push(new Headers(headers).get("x-mail-page-user"));
    if (refused) {
      const error = { code: "USER_CHANGED", message: "Another user", errorValues: {} };
      return Response.json({ success: false, message: "", error }, { status: 409 });
    }
  }
  return Response.json({ success: true, data: { id: "u-1", userPreferences: {} } });
}) as unknown as typeof fetch);
let sessionReads = 0;
const harnessNextAuth = { ...(await import("next-auth/react")) };
mock.module("next-auth/react", () => ({
  ...harnessNextAuth,
  getSession: async () => {
    sessionReads++;
    return null;
  },
}));

beforeEach(() => {
  puts = [];
  refused = false;
  sessionReads = 0;
});
afterEach(restore);
afterAll(() => {
  fetches.mockRestore();
  mock.module("next-auth/react", () => harnessNextAuth);
});

function AccountMenu() {
  const { onChange } = useDarkMode();
  const { mutate } = useUpdateMe();
  return (
    <>
      <button onClick={() => void onChange(true)}>Dark mode</button>
      <button onClick={() => mutate({ defaultOrganizationId: "org-2" })}>Other organization</button>
    </>
  );
}

test.each(["Dark mode", "Other organization"])(
  "%s is saved in the name of the page's user",
  async (choice) => {
    await press(await renderMail(<AccountMenu />), choice);
    expect(puts).toEqual(["u-1"]);
    expect(sessionReads).toBe(0);
  }
);

test("a save refused because somebody else signed in makes the page ask who it is", async () => {
  refused = true;
  await press(await renderMail(<AccountMenu />), "Dark mode");
  expect(sessionReads).toBe(1);
  expect(toasts).toHaveLength(1);
});

test("a mark as read of the bell refused because somebody else signed in makes the page ask who it is", async () => {
  const error = { code: "USER_CHANGED", message: "Another user", errorValues: {} };
  const adapter: AxiosAdapter = async (config) => {
    const data = { success: false, message: "", error };
    const response = { status: 409, statusText: "", headers: {}, config, data };
    throw new AxiosError("Conflict", AxiosError.ERR_BAD_REQUEST, config, null, response);
  };
  const before = sharedApi.defaults.adapter;
  sharedApi.defaults.adapter = adapter;
  try {
    await renderMail(<AccountMenu />);
    const read = markInboxRead("org-1", "11111111-1111-4111-8111-111111111111");
    expect(await read.catch((refusal: unknown) => refusal)).toMatchObject({ code: "USER_CHANGED" });
  } finally {
    sharedApi.defaults.adapter = before;
  }
  expect(sessionReads).toBe(1);
});
