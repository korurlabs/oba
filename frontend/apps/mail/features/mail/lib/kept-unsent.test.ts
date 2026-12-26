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

test("a full storage loses only the kept text as the page leaves, and says so in the log", () => {
  const log = spyOn(console, "error").mockImplementation(() => undefined);
  const setItem = spyOn(sessionStorage, "setItem").mockImplementation(() => {
    throw new DOMException("full", "QuotaExceededError");
  });
  expect(() => keepUnsent("u-1", TEXTS)).not.toThrow();
  expect(log).toHaveBeenCalledTimes(1);
  setItem.mockRestore();
  log.mockRestore();
});

test("kept text that cannot be read is not taken for nothing kept, and is gone afterwards", () => {
  const getItem = spyOn(sessionStorage, "getItem").mockImplementation(() => {
    throw new DOMException("blocked", "SecurityError");
  });
  expect(() => takeUnsent("u-1")).toThrow("blocked");
  getItem.mockRestore();

  sessionStorage.setItem("oba-mail-unsent-1", "{half");
  expect(() => takeUnsent("u-1")).toThrow();
  expect(takeUnsent("u-1")).toBeNull();
});
