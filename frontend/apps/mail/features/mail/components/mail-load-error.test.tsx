import { afterEach, describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { press, renderMail, restore } from "../__tests__/harness";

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
