import { afterAll, afterEach, beforeEach, expect, mock, spyOn, test } from "bun:test";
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
