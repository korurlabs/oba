import { afterEach, expect, setSystemTime, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import { KayaApiError } from "@/lib/api/errors";
import appMessages from "@/locales/en.json";

import { DutyLoadError, DutyStatusBadge, useDutyErrorText, useDutyTimes } from "./duty-parts";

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
const refusal = (code: string) => new KayaApiError("The server says no", 409, code);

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
  ["PAUSED", "Paused by the Agents app"],
  ["STOPPED", "Stopped"],
] as const)("the status %s reads as %s", (status, label) => {
  expect(markup(<DutyStatusBadge status={status} />)).toContain(`>${label}<`);
});

test.each(Object.entries(appMessages.duties.errors))("%s reads as its text", (code, text) => {
  expect(markup(<ErrorText error={refusal(code)} />)).toBe(text);
});

test("a code without a text, and an error without a code, read as everywhere in Kaya", () => {
  const known = appMessages.apiErrors.refusals.KAY_CFG_004;
  expect(markup(<ErrorText error={refusal("KAY_CFG_004")} />)).toBe(known);
  expect(markup(<ErrorText error={refusal("KAY_NEW_999")} />)).toBe("The server says no");
  expect(markup(<ErrorText error={new Error("Broken")} />)).toBe("Broken");
});

test.each([
  ["ORG_SEC_003", "The duties cannot be shown"],
  ["AGT_SEC_002", "The duties cannot be shown"],
  ["KAY_DTY_001", "This duty does not exist"],
  ["GEN_API_001", "This duty does not exist"],
  ["GEN_INT_001", "This page could not be loaded"],
])("a page refused with %s is titled %s", (code, title) => {
  const html = markup(<DutyLoadError error={refusal(code)} onRetry={() => undefined} />);
  expect(html).toContain(`${title}</div>`);
});
