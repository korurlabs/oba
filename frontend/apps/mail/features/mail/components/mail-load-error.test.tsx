import { afterEach, describe, expect, mock, spyOn, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { markSigningOut } from "@oba/shared/libs/auth/session-recovery";
import { press, renderMail, restore, tabHolds, toasts } from "../__tests__/harness";
import { keepUnsent } from "../lib/kept-unsent";

const logout = { ...(await import("@oba/shared/libs/auth/logout-client")) };
const submitLogout = mock(markSigningOut);
mock.module("@oba/shared/libs/auth/logout-client", () => ({ ...logout, submitLogout }));
const { MailLoadError, MailRefreshError } = await import("./mail-load-error");

afterEach(restore);

const noMailbox = new ApiError("refused", { status: 404, code: "STW_NOT_001" });

describe("MailLoadError", () => {
  test("says as an alert what is wrong and tries again when asked", async () => {
    let tries = 0;
    const error = new ApiError("refused", { status: 502 });
    const screen = await renderMail(<MailLoadError error={error} onRetry={() => (tries += 1)} />);
    expect(screen.byAttribute("role", "alert")[0]?.text).toContain(
      "The mail server does not answer"
    );
    await press(screen, "Try again");
    expect(tries).toBe(1);
  });

  test("offers a sign-in instead of a retry when the session ended", async () => {
    const error = new ApiError("refused", { status: 401 });
    const screen = await renderMail(<MailLoadError error={error} onRetry={() => undefined} />);
    expect(screen.byTag("button").map((button) => button.text)).toEqual(["Sign in again"]);
  });

  test("ends a session that Mail refuses, and says what that does to the other apps", async () => {
    const error = new ApiError("refused", { status: 401, code: "GEN_AUT_001" });
    const screen = await renderMail(<MailLoadError error={error} onRetry={() => undefined} />);
    expect(screen.text()).toContain("other Oba apps in this browser then ask you to sign in again");
    expect(submitLogout).not.toHaveBeenCalled();
    await press(screen, "Sign in again");
    expect(submitLogout).toHaveBeenCalledTimes(1);
    keepUnsent("u-1", { mails: { new: { text: "Half a mail" } } });
    expect(tabHolds("Half a mail")).toBe(true);
  });

  test("warns before a sign-in that a tab without storage loses the unsent text", async () => {
    submitLogout.mockClear();
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    const setItem = spyOn(sessionStorage, "setItem").mockImplementation(() => {
      throw new DOMException("blocked", "SecurityError");
    });
    const error = new ApiError("refused", { status: 401, code: "GEN_AUT_001" });
    const screen = await renderMail(<MailLoadError error={error} onRetry={() => undefined} />);
    await press(screen, "Sign in again");
    expect(submitLogout).not.toHaveBeenCalled();
    expect(toasts.at(-1)).toMatchObject({
      text: "This browser tab cannot keep what you have not sent over a new sign-in. Copy it first.",
      action: { label: "Sign in anyway" },
    });
    toasts.at(-1)?.action?.onClick();
    expect(submitLogout).toHaveBeenCalledTimes(1);
    setItem.mockRestore();
    log.mockRestore();
  });

  test("tells no mailbox of one's own from a shared one the user is not in", async () => {
    const own = await renderMail(<MailLoadError error={noMailbox} onRetry={() => undefined} />);
    expect(own.text()).toContain("Your account has no mailbox yet");
    const shared = await renderMail(
      <MailLoadError error={noMailbox} onRetry={() => undefined} isSharedMailbox />
    );
    expect(shared.text()).toContain("You are not in this mailbox");
  });

  test("a sign-in without a mailbox hears that also in a shared one", async () => {
    const error = new ApiError("refused", { status: 403, code: "MAIL_SEC_002" });
    const screen = await renderMail(
      <MailLoadError error={error} onRetry={() => undefined} isSharedMailbox />
    );
    expect(screen.text()).toContain("Your account has no mailbox yet");
    expect(screen.text()).toContain("Ask an admin for help.");
  });
});

describe("MailRefreshError", () => {
  test("says that what is shown may be old, and refreshes when asked", async () => {
    let tries = 0;
    const screen = await renderMail(
      <MailRefreshError error={new Error("late")} onRetry={() => (tries += 1)} />
    );
    expect(screen.byAttribute("role", "status")[0]?.text).toContain("This may be out of date");
    await press(screen, "Try again");
    expect(tries).toBe(1);
  });
});

describe("text kept over a new sign-in", () => {
  test("that cannot be read is named as lost, and Mail still opens", async () => {
    const log = spyOn(console, "error").mockImplementation(() => undefined);
    sessionStorage.setItem("oba-mail-unsent-2", "{half");
    const screen = await renderMail(<MailLoadError error={noMailbox} onRetry={() => undefined} />);
    expect(screen.byAttribute("role", "alert")).toHaveLength(1);
    expect(toasts.map(({ text }) => text)).toEqual([
      "What you had not sent could not be brought back after the new sign-in.",
    ]);
    expect(log).toHaveBeenCalledTimes(1);
    log.mockRestore();
  });
});
