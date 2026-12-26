import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import {
  changeErrorKey,
  ensureSent,
  isMailElsewhere,
  isMailGone,
  isSendUnclear,
  recipientRefusalOf,
} from "./change-error";

const refusal = (status?: number, code?: string) => new ApiError("refused", { status, code });

describe("a refused recipient", () => {
  test("names every invalid address, and the most recipients the server takes", () => {
    const invalid = new ApiError("refused", {
      status: 422,
      code: "MAIL_VAL_004",
      errorValues: { recipients: ["mert@", "selin"] },
    });
    expect(changeErrorKey(invalid)).toBe("recipientsInvalid");
    expect(recipientRefusalOf(invalid).addresses).toEqual(["mert@", "selin"]);
    const tooMany = new ApiError("refused", {
      status: 422,
      code: "MAIL_VAL_013",
      errorValues: { limit: 40 },
    });
    expect(recipientRefusalOf(tooMany)).toEqual({ addresses: [], most: 40 });
  });
});

describe("a refused change", () => {
  test.each([
    ["MAIL_NOT_002", "undoTooLate"],
    ["MAIL_STA_001", "notPutBack"],
    ["MAIL_NOT_004", "noInvitation"],
    ["MAIL_VAL_003", "senderRefused"],
    ["MAIL_VAL_004", "recipientInvalid"],
    ["MAIL_VAL_005", "notSent"],
    ["MAIL_UPS_002", "sendUnclear"],
    ["STW_VAL_001", "filesTooLarge"],
    ["STW_VAL_002", "fileGone"],
    ["STW_VAL_003", "mailboxFull"],
    ["GEN_API_008", "mailTooLarge"],
    ["MAIL_VAL_013", "tooManyRecipients"],
    ["GEN_VAL_001", null],
  ] as const)("%s is told as %s", (code, key) => {
    expect(changeErrorKey(refusal(422, code))).toBe(key);
  });

  test.each([
    ["MAIL_NOT_001", true],
    ["MAIL_VAL_010", true],
    ["MAIL_NOT_004", true],
    ["MAIL_NOT_002", false],
  ] as const)("after %s the page reloads what it shows of the mail: %o", (code, isOld) => {
    expect(isMailElsewhere(refusal(404, code))).toBe(isOld);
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

describe("an answer without an error", () => {
  const answer = (data: object | null) =>
    ({ success: true, data }) as Parameters<typeof ensureSent>[0];
  const ghost = ["ghost@korur.example"];

  test("passes when the mail was sent, also when some addresses did not get it", () => {
    const sent = answer({ undoToken: "t", outcome: "sent", refusedRecipients: ghost });
    expect(ensureSent(sent)).toEqual(sent as ReturnType<typeof ensureSent>);
  });

  test.each([
    [{ outcome: "recipientOutside", refusedRecipients: ghost }, "recipientOutside", ghost],
    [{ outcome: "recipientRefused", refusedRecipients: ghost }, "recipientRefused", ghost],
    [{ outcome: "recipientRefused", refusedRecipients: [] }, "notSent", []],
    [{ outcome: "somethingNew", refusedRecipients: ghost }, "sendUnclear", []],
    [{ undoToken: "t" }, "sendUnclear", []],
    [null, "sendUnclear", []],
  ])("%j does not count as sent", (data, key, addresses) => {
    let error: unknown;
    try {
      ensureSent(answer(data));
    } catch (caught) {
      error = caught;
    }
    expect(changeErrorKey(error)).toBe(key as ReturnType<typeof changeErrorKey>);
    expect(error).toMatchObject({ addresses });
    expect(isSendUnclear(error)).toBe(key === "sendUnclear");
  });
});
