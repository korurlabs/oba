import { afterEach, expect, setSystemTime, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import { SkillsApiError } from "@/lib/api/errors";
import appMessages from "@/locales/en.json";

import { DutyStatusBadge, useDutyErrorText, useDutyTimes } from "./duty-parts";

const messages = { ...sharedMessages, ...appMessages };
const markup = (node: ReactElement, timeZone = "UTC") =>
  renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone={timeZone}>
      {node}
    </NextIntlClientProvider>
  );

afterEach(() => void setSystemTime());

function Times() {
  const { daily, next } = useDutyTimes()("06:30");
  return `${daily}, next ${next}`;
}

const ErrorText = ({ error }: { error: unknown }) => useDutyErrorText()(error);
const refusal = (code: string) => new SkillsApiError("The server says no", 409, code);

/** Clock, day and zone name belong to the next due moment, also when daylight saving starts before it. */
test.each([
  ["UTC", "2026-12-29T07:00Z", "06:30 UTC, next Dec 30, 2026, 06:30 UTC"],
  ["Asia/Dubai", "2026-12-29T07:00Z", "06:30 UTC (10:30 GMT+4), next Dec 30, 2026, 10:30 GMT+4"],
  ["America/Denver", "2026-12-29T07:00Z", "06:30 UTC (23:30 MST), next Dec 29, 2026, 23:30 MST"],
  ["America/New_York", "2026-03-08T06:59Z", "06:30 UTC (02:30 EDT), next Mar 9, 2026, 02:30 EDT"],
])("words the daily time in %s at %s", (timeZone, now, expected) => {
  setSystemTime(new Date(now));
  expect(markup(<Times />, timeZone)).toBe(expected);
});

test.each([
  ["ACTIVE", "Active"],
  ["PAUSED", "Paused by the Skills app"],
  ["STOPPED", "Stopped"],
] as const)("the status %s reads as %s", (status, label) => {
  expect(markup(<DutyStatusBadge status={status} />)).toContain(`>${label}<`);
});

test.each([
  "SKL_DTY_001",
  "SKL_DTY_002",
  "SKL_DTY_003",
  "SKL_DTY_004",
  "APP_VAL_002",
  "SKL_VAL_002",
  "SKL_NF_001",
  "ORG_SEC_003",
  "AGT_SEC_002",
  "GEN_API_001",
] as const)("%s reads as its text", (code) => {
  expect(markup(<ErrorText error={refusal(code)} />)).toBe(appMessages.duties.errors[code]);
});

test("a code without a text, and an error without a code, read as everywhere in Skills", () => {
  const known = appMessages.apiErrors.refusals.SKL_CFG_004;
  expect(markup(<ErrorText error={refusal("SKL_CFG_004")} />)).toBe(known);
  expect(markup(<ErrorText error={refusal("SKL_NEW_999")} />)).toBe("The server says no");
  expect(markup(<ErrorText error={new Error("Broken")} />)).toBe("Broken");
});
