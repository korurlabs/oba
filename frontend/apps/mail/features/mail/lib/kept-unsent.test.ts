import { expect, test } from "bun:test";
import { markSigningOut } from "@oba/shared/libs/auth/session-recovery";
import { tabHolds } from "../__tests__/harness";
import { keepOverSignOut, keepUnsent, takeUnsent } from "./kept-unsent";

const TEXTS = { mails: { new: { text: "Half a mail" } } };

test("a logout drops the text, but not one that leads to a new sign-in of the same user", () => {
  keepUnsent("u-1", TEXTS);
  markSigningOut();
  keepUnsent("u-1", TEXTS);
  expect(tabHolds("Half a mail")).toBe(false);

  keepOverSignOut();
  keepUnsent("u-1", TEXTS);
  expect(takeUnsent<typeof TEXTS>("u-1")).toEqual(TEXTS);

  keepUnsent("u-1", TEXTS);
  expect(takeUnsent("u-2")).toBeNull();
  expect(tabHolds("Half a mail")).toBe(false);
});
