import { afterEach, expect, spyOn, test } from "bun:test";
import { AxiosError, AxiosHeaders, type AxiosResponse } from "axios";
import { ApiError } from "@oba/shared/api/axios";
import { busyUntil } from "./busy";

const NOW = 1_000_000;
const now = spyOn(Date, "now").mockReturnValue(NOW);
afterEach(() => now.mockReturnValue(NOW));

/** A busy refusal as the API client makes it, with the header the server or a proxy sent. */
function busy(retryAfter?: string, code = "STW_API_003") {
  const headers = new AxiosHeaders(retryAfter === undefined ? {} : { "retry-after": retryAfter });
  const response = { status: 429, headers } as AxiosResponse;
  const cause = new AxiosError("busy", "ERR_BAD_RESPONSE", undefined, undefined, response);
  return new ApiError("busy", { status: 429, code, cause });
}

const waitOf = (error: ApiError) => ((busyUntil(error) ?? NOW) - NOW) / 1000;

test.each([
  ["the time the server names", "2", 2],
  ["five seconds without a header", undefined, 5],
  ["five seconds for a header it cannot read, such as a date", "Wed, 21 Oct 2026 07:28:00 GMT", 5],
  ["five seconds for a time below zero", "-3", 5],
  ["no more than a minute", "3600", 60],
])("waits %s", (_, header, seconds) => {
  expect(waitOf(busy(header))).toBe(seconds);
});

test("counts the wait from the first look at a refusal", () => {
  const error = busy("2");
  busyUntil(error);
  now.mockReturnValue(NOW + 1500);
  expect(busyUntil(error)).toBe(NOW + 2000);
});

test("has no wait for a used upload quota or another refusal", () => {
  expect(busyUntil(busy("2", "STW_API_001"))).toBeNull();
  expect(busyUntil(new ApiError("gone", { status: 404 }))).toBeNull();
});
