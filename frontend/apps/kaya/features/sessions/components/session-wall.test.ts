import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";
import { createSerializer } from "nuqs";

import en from "@/locales/en.json";

import { sessionFilterParams, type SessionFilterParams } from "../hooks/use-session-filter-params";
import { sessionFilterCategories, sessionsFiltered } from "./session-filters";
import { toQuery } from "./session-wall";

// The real English messages, so each filter reads as on screen.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "sessions" });
const tPlan = createTranslator({ locale: "en", messages, namespace: "claudePlan" });

const NONE: SessionFilterParams = {
  search: null,
  repositoryId: null,
  userId: null,
  machineId: null,
  model: null,
  accountOrganizationUuid: null,
  accountId: null,
  ended: null,
  page: 1,
};

describe("the wall's filters", () => {
  test("keep no stage in the URL", () => {
    const serialize = createSerializer(sessionFilterParams);
    expect(serialize({ repositoryId: "r1" })).toBe("?repositoryId=r1");
    expect(Object.keys(sessionFilterParams)).not.toContain("stage");
  });

  test("pass only the set filters to the API", () => {
    expect(toQuery(NONE)).toEqual({ page: 1, amount: 60 });
    expect(toQuery({ ...NONE, repositoryId: "r1", ended: false })).toEqual({
      page: 1,
      amount: 60,
      repositoryId: "r1",
      ended: false,
    });
  });

  /** The account page links to the wall with its id, which the wall sends on to the API. */
  test("keep the Claude account in the URL and pass it to the API", () => {
    const serialize = createSerializer(sessionFilterParams);
    expect(serialize({ accountId: "acc-1" })).toBe("?accountId=acc-1");
    expect(toQuery({ ...NONE, accountId: "acc-1" })).toEqual({
      page: 1,
      amount: 60,
      accountId: "acc-1",
    });
  });
});

describe("the wall's filter categories", () => {
  const options = {
    users: [{ id: "u1", displayName: "Ada" }],
    machines: [
      { id: "m1", machineName: "ada-mac", userId: "u1" },
      { id: "m2", machineName: "bob-mac", userId: "u2" },
    ],
    models: ["opus"],
    subscriptions: [],
  } as unknown as Parameters<typeof sessionFilterCategories>[4];

  test("count the search and every filter, but not the page", () => {
    expect(sessionsFiltered(NONE)).toBe(false);
    expect(sessionsFiltered({ ...NONE, page: 3 })).toBe(false);
    expect(sessionsFiltered({ ...NONE, search: "fix" })).toBe(true);
    expect(sessionsFiltered({ ...NONE, ended: false })).toBe(true);
    expect(sessionsFiltered({ ...NONE, accountId: "acc-1" })).toBe(true);
  });

  /**
   * The account category offers every account by its email, with its Claude
   * organization as the hint, keeps an account chosen in the URL that the list
   * no longer holds, and sends the chosen id.
   */
  test("the account category offers the accounts by email and sends the id", () => {
    const changes: Partial<SessionFilterParams>[] = [];
    const accounts = [
      { id: "acc-1", accountEmail: "ada@korur.com", accountOrganizationName: "Korur" },
      { id: "acc-2", accountEmail: "bob@gmail.com", accountOrganizationName: null },
    ] as unknown as Parameters<typeof sessionFilterCategories>[7];
    const account = sessionFilterCategories(
      t,
      tPlan,
      { ...NONE, accountId: "acc-gone" },
      (change) => changes.push(change),
      options,
      [],
      true,
      accounts
    ).find((category) => category.key === "accountId");
    if (account?.mode !== "single") throw new Error("account is a single select");
    expect(account.label).toBe("Claude account");
    expect(account.options).toEqual([
      { value: "acc-1", label: "ada@korur.com", hint: "Korur" },
      { value: "acc-2", label: "bob@gmail.com", hint: undefined },
      { value: "acc-gone", label: "acc-gone" },
    ]);
    expect(account.value).toBe("acc-gone");
    account.onChange("acc-1");
    expect(changes).toEqual([{ accountId: "acc-1" }]);
  });

  /** Choosing a user narrows the machine choices and clears a machine of another user. */
  test("a user narrows the machines and choosing one clears the machine", () => {
    const changes: Partial<SessionFilterParams>[] = [];
    const categories = sessionFilterCategories(
      t,
      tPlan,
      { ...NONE, userId: "u1", machineId: "m9" },
      (change) => changes.push(change),
      options,
      [],
      true
    );
    const machine = categories.find((category) => category.key === "machineId");
    // m9 is no longer offered, but stays listed so it can be cleared.
    expect(machine?.options.map((option) => option.value)).toEqual(["m1", "m9"]);
    const user = categories.find((category) => category.key === "userId");
    if (user?.mode !== "single") throw new Error("user is a single select");
    user.onChange(null);
    expect(changes).toEqual([{ userId: null, machineId: null }]);
  });

  /** The Session filter sends the ended flag the API expects. */
  test("the session category maps to the ended boolean", () => {
    const changes: Partial<SessionFilterParams>[] = [];
    const ended = sessionFilterCategories(
      t,
      tPlan,
      { ...NONE, ended: true },
      (c) => changes.push(c),
      options,
      [],
      true
    ).find((category) => category.key === "ended");
    if (ended?.mode !== "single") throw new Error("ended is a single select");
    expect(ended.value).toBe("true");
    ended.onChange("false");
    ended.onChange(null);
    expect(changes).toEqual([{ ended: false }, { ended: null }]);
  });

  describe("the user category", () => {
    const oneUser = options;
    const twoUsers = {
      ...options,
      users: [
        { id: "u1", displayName: "Ada" },
        { id: "u2", displayName: "Bob" },
      ],
    } as unknown as Parameters<typeof sessionFilterCategories>[4];
    const keys = (
      filters: SessionFilterParams,
      users: typeof options,
      readsEverySession: boolean
    ): string[] =>
      sessionFilterCategories(t, tPlan, filters, () => undefined, users, [], readsEverySession).map(
        (category) => category.key
      );

    test("is omitted for a non-admin with one user", () => {
      expect(keys(NONE, oneUser, false)).not.toContain("userId");
    });

    test("is omitted for a non-admin before the options load", () => {
      expect(keys(NONE, undefined, false)).not.toContain("userId");
    });

    test("is kept for a non-admin with two users", () => {
      expect(keys(NONE, twoUsers, false)).toContain("userId");
    });

    test("is kept for an admin with one user", () => {
      expect(keys(NONE, oneUser, true)).toContain("userId");
    });

    test("is kept for a non-admin with a user chosen in the URL", () => {
      expect(keys({ ...NONE, userId: "u2" }, oneUser, false)).toContain("userId");
    });

    test("leaves every other category in place when omitted", () => {
      expect(keys(NONE, oneUser, false)).toEqual([
        "repositoryId",
        "machineId",
        "model",
        "accountOrganizationUuid",
        "accountId",
        "ended",
      ]);
    });
  });
});
