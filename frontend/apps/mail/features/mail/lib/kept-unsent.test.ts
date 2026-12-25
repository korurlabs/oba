import { expect, test } from "bun:test";
import { markSigningOut } from "@oba/shared/libs/auth/session-recovery";
import { tabHolds } from "../__tests__/harness";
import { keepUnsent, takeUnsent } from "./kept-unsent";

const TEXTS = { mails: { new: { text: "Half a mail" } } };

test("only the user who wrote the text gets it back, and a logout drops it", () => {
  keepUnsent("u-1", TEXTS);
  expect(takeUnsent<typeof TEXTS>("u-1")).toEqual(TEXTS);

  keepUnsent("u-1", TEXTS);
  expect(takeUnsent("u-2")).toBeNull();
  expect(tabHolds("Half a mail")).toBe(false);

  markSigningOut();
  keepUnsent("u-1", TEXTS);
  expect(tabHolds("Half a mail")).toBe(false);
});
