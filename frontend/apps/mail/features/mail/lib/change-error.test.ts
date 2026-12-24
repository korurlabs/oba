import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { changeErrorKey, isMailGone, isSendUnclear, refusedAddresses } from "./change-error";

const refusal = (status?: number, code?: string) => new ApiError("refused", { status, code });

describe("a refused change", () => {
  test.each([
    ["MAIL_NOT_002", "undoTooLate"],
    ["MAIL_VAL_003", "senderRefused"],
    ["MAIL_VAL_004", "recipientInvalid"],
    ["MAIL_VAL_005", "notSent"],
    ["MAIL_UPS_002", "sendUnclear"],
    ["GEN_VAL_001", null],
  ] as const)("%s is told as %s", (code, key) => {
    expect(changeErrorKey(refusal(422, code))).toBe(key);
  });

  test("a refused address is named, and without its name the mail is only not sent", () => {
    const errorValues = { recipients: ["ghost@korur.example"] };
    const named = new ApiError("refused", { status: 422, code: "MAIL_VAL_007", errorValues });
    expect(changeErrorKey(named)).toBe("recipientRefused");
    expect(refusedAddresses(named)).toEqual(["ghost@korur.example"]);
    expect(changeErrorKey(refusal(422, "MAIL_VAL_006"))).toBe("notSent");
  });

  test("a bug in the page has no text of its own", () => {
    expect(changeErrorKey(new TypeError("a bug"))).toBeNull();
    expect(isMailGone(new TypeError("a bug"))).toBe(false);
  });

  test.each([
    ["no answer at all", refusal(), true],
    ["an unknown failure of the server", refusal(500), true],
    ["a proxy that gave up", refusal(504), true],
    ["a server that does not know either", refusal(502, "MAIL_UPS_002"), true],
    ["a mail server that was never reached", refusal(502, "STW_UPS_001"), false],
    ["mail that is not set up", refusal(503, "MAIL_UPS_001"), false],
    ["a refused address", refusal(422, "MAIL_VAL_005"), false],
  ] as const)("after %s the mail may have been sent: %o", (_, error, isUnclear) => {
    expect(isSendUnclear(error)).toBe(isUnclear);
  });
});
