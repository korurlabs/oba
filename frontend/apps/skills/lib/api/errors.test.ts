import { describe, expect, test } from "bun:test";
import { AxiosError, type AxiosResponse } from "axios";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { errorMessage } from "./error-text";
import { ERROR_CODES, SkillsApiError, toSkillsApiError } from "./errors";

// The real English messages, so each failure is checked in the words a person reads.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "apiErrors" });

function refused(status: number, body: unknown): AxiosError {
  const response = { status, data: body } as AxiosResponse;
  return new AxiosError("Request failed", "ERR_BAD_REQUEST", undefined, undefined, response);
}

describe("SkillsApiError.isNotMember", () => {
  test("is true for a 403 of a missing membership or an unknown organization", () => {
    expect(new SkillsApiError("x", 403, ERROR_CODES.NOT_MEMBER).isNotMember).toBe(true);
  });

  test("is true for a 403 of a disabled membership or organization", () => {
    expect(new SkillsApiError("x", 403, ERROR_CODES.SKILLS_MEMBERSHIP_DISABLED).isNotMember).toBe(true);
    expect(new SkillsApiError("x", 403, ERROR_CODES.MEMBERSHIP_DISABLED).isNotMember).toBe(true);
    expect(new SkillsApiError("x", 403, ERROR_CODES.ORGANIZATION_DISABLED).isNotMember).toBe(true);
  });

  test("is true for a 404 of a missing membership or organization", () => {
    expect(new SkillsApiError("x", 404, ERROR_CODES.MEMBERSHIP_NOT_FOUND).isNotMember).toBe(true);
    expect(new SkillsApiError("x", 404, ERROR_CODES.ORGANIZATION_NOT_FOUND).isNotMember).toBe(true);
  });

  test("is false for the same codes under another status and for other 403 codes", () => {
    expect(new SkillsApiError("x", 401, ERROR_CODES.MEMBERSHIP_DISABLED).isNotMember).toBe(false);
    expect(new SkillsApiError("x", 403, ERROR_CODES.MEMBERSHIP_NOT_FOUND).isNotMember).toBe(false);
    expect(new SkillsApiError("x", 404, ERROR_CODES.ORGANIZATION_DISABLED).isNotMember).toBe(false);
    expect(new SkillsApiError("x", 400, ERROR_CODES.NOT_MEMBER).isNotMember).toBe(false);
    expect(new SkillsApiError("x", 403, "ORG_SEC_003").isNotMember).toBe(false);
    expect(new SkillsApiError("x", 403, "GEN_SEC_003").isNotMember).toBe(false);
    expect(new SkillsApiError("x", 403, null).isNotMember).toBe(false);
  });
});

describe("toSkillsApiError", () => {
  test("keeps the envelope's code, message and values", () => {
    const error = toSkillsApiError(
      refused(409, {
        success: false,
        error: {
          code: "SKL_VAL_008",
          message: "Refused",
          errorValues: { email: "ada@example.com" },
        },
      })
    );
    expect(error.status).toBe(409);
    expect(error.code).toBe("SKL_VAL_008");
    expect(error.message).toBe("Refused");
    expect(error.errorValues).toEqual({ email: "ada@example.com" });
  });

  /** An envelope without a message is marked as such, and reads with its status and code. */
  test("names the code when the envelope has no message", () => {
    const error = toSkillsApiError(refused(404, { success: false, error: { code: "SKL_NF_001" } }));
    expect(error.failure).toBe("noMessage");
    expect(errorMessage(t, error)).toBe("The Skills app answered 404 (SKL_NF_001)");
    expect(error.errorValues).toEqual({});
  });

  /** A body that is no envelope leaves only the status, which the words name. */
  test("falls back to the status when the body is no envelope", () => {
    const error = toSkillsApiError(refused(502, "<html>bad gateway</html>"));
    expect(error.status).toBe(502);
    expect(error.code).toBeNull();
    expect(error.failure).toBe("noMessage");
    expect(errorMessage(t, error)).toBe("The Skills app answered 502");
  });

  /** A call without an answer is marked unreachable and reads with the network's reason. */
  test("reports a call that never got an answer", () => {
    const error = toSkillsApiError(new AxiosError("timeout of 10000ms exceeded", "ECONNABORTED"));
    expect(error.status).toBeNull();
    expect(error.failure).toBe("unreachable");
    expect(errorMessage(t, error)).toBe(
      "The Skills app could not be reached: timeout of 10000ms exceeded"
    );
  });

  test("returns a SkillsApiError unchanged and wraps anything else", () => {
    const own = new SkillsApiError("x", 403, "GEN_SEC_003");
    expect(toSkillsApiError(own)).toBe(own);
    expect(toSkillsApiError(new Error("boom")).message).toBe("boom");
    expect(toSkillsApiError("text").message).toBe("text");
  });
});
