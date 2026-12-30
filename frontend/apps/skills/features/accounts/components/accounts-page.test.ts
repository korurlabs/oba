import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import type { AccountListResponse } from "../schemas";
import { searchAccounts } from "./accounts-page";

function account(id: string, email: string, organization: string | null, users: string[]) {
  return {
    id,
    accountEmail: email,
    accountOrganizationName: organization,
    users: users.map((displayName: string, index: number) => ({
      userId: `${id}-${index}`,
      displayName,
    })),
  } as unknown as AccountListResponse;
}

// The real English messages, typed as the app's provider types them, so each
// text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "accounts" });

const ACCOUNTS = [
  account("a", "ada@korur.com", "Korur", ["Ada Lovelace"]),
  account("b", "bob@example.com", null, ["Bob"]),
];

describe("searchAccounts", () => {
  /** A blank search filters no account out. */
  test("an empty search keeps every account", () => {
    expect(searchAccounts(t, ACCOUNTS, "  ").map((entry) => entry.id)).toEqual(["a", "b"]);
  });

  /** The search matches the e-mail, the organization, the Personal label or a user, in any case. */
  test("matches the e-mail, the organization or a user, ignoring case", () => {
    expect(searchAccounts(t, ACCOUNTS, "EXAMPLE").map((entry) => entry.id)).toEqual(["b"]);
    expect(searchAccounts(t, ACCOUNTS, "korur").map((entry) => entry.id)).toEqual(["a"]);
    expect(searchAccounts(t, ACCOUNTS, "personal").map((entry) => entry.id)).toEqual(["b"]);
    expect(searchAccounts(t, ACCOUNTS, "lovelace").map((entry) => entry.id)).toEqual(["a"]);
  });
});
