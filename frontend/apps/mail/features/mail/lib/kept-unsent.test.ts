import { expect, spyOn, test } from "bun:test";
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

test("a storage that is full or blocked loses only the kept text, never the page", () => {
  const log = spyOn(console, "error").mockImplementation(() => undefined);
  const setItem = spyOn(sessionStorage, "setItem").mockImplementation(() => {
    throw new DOMException("full", "QuotaExceededError");
  });
  expect(() => keepUnsent("u-1", TEXTS)).not.toThrow();
  const getItem = spyOn(sessionStorage, "getItem").mockImplementation(() => {
    throw new DOMException("blocked", "SecurityError");
  });
  expect(takeUnsent("u-1")).toBeNull();
  expect(log).toHaveBeenCalledTimes(2);
  getItem.mockRestore();
  setItem.mockRestore();
  log.mockRestore();
});
