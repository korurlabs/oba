import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import { LOCALE, messages } from "@/lib/i18n/messages";

// The member list as the query hands it over: loading, failed, or answered.
let members: { data: unknown; error: unknown } = { data: undefined, error: null };
const actualMembers = { ...(await import("@/features/members/hooks/use-members")) };
mock.module("@/features/members/hooks/use-members", () => ({
  ...actualMembers,
  useMembers: () => members,
}));
afterAll(() => {
  mock.module("@/features/members/hooks/use-members", () => actualMembers);
});

const { MemberLink } = await import("./member-link");

function markup(userId: string, name?: string | null): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone="UTC">
      <MemberLink userId={userId} name={name} />
    </NextIntlClientProvider>
  );
}

describe("MemberLink", () => {
  test("a grey bar holds the place while the members load, never a wrong word", () => {
    members = { data: undefined, error: null };
    const html = markup("u-1");
    expect(html).toContain("Loading the name");
    expect(html).not.toContain("former member");
  });

  test("a failed read names an unknown user, not a former member", () => {
    members = { data: undefined, error: new Error("down") };
    const html = markup("u-1");
    expect(html).toContain("Unknown user");
    expect(html).not.toContain("former member");
  });

  /** A name the API sent shows at once, even while the list loads; a blank one counts as none. */
  test("a sent name shows without waiting for the member list", () => {
    members = { data: undefined, error: null };
    const html = markup("u-bot", "build-agent");
    expect(html).toContain('href="/?userId=u-bot">build-agent</a>');
    expect(html).not.toContain("Loading the name");
    expect(markup("u-1", " ")).toContain("Loading the name");
  });

  test("a listed member shows by name and one missing from the answer as a former member", () => {
    members = { data: { data: [{ userId: "u-1", displayName: "Ada" }] }, error: null };
    expect(markup("u-1")).toContain(">Ada<");
    expect(markup("u-gone")).toContain("A former member");
  });
});
