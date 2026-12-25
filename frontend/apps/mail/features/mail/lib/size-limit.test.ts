import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { limitOf } from "./size-limit";

const MB = 1024 * 1024;
const tooLarge = (errorValues: Record<string, unknown>) =>
  new ApiError("refused", { status: 413, code: "GEN_API_008", errorValues });

describe("the size the server takes", () => {
  test.each([
    ["the limit it names", tooLarge({ limitBytes: 26 * MB }), 26],
    ["a part of a megabyte, rounded down", tooLarge({ limitBytes: Math.round(1.55 * MB) }), 1.5],
    ["the most of one mail without a limit", tooLarge({}), 25],
    ["the most of one mail for a limit it cannot read", tooLarge({ limitBytes: "26" }), 25],
    ["the most of one mail for another failure", new TypeError("a bug"), 25],
  ] as const)("is %s", (_, error, megabytes) => {
    expect(limitOf(error)).toBe(megabytes);
  });
});
