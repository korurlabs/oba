import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { ChatThreadSummaryResponse } from "../schemas";
import { ChatThreadSummary } from "./chat-thread-summary";

const person = (userId: string, firstName: string, lastName: string) => ({
  userId,
  firstName,
  lastName,
  email: `${userId}@example.com`,
  member: true,
});

const users = { ada: person("ada", "Ada", "Lovelace"), can: person("can", "Can", "Demir") };

function render(thread: Partial<ChatThreadSummaryResponse>): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatThreadSummary
        thread={{
          threadId: "t1",
          title: "Drill prep",
          messageCount: 4,
          lastMessageAt: "2026-11-30T09:00:00Z",
          status: "ACTIVE",
          memberPreviewIds: ["ada", "can", "gone"],
          memberCount: 5,
          ...thread,
        }}
        users={users}
        onOpen={() => {}}
      />
    </NextIntlClientProvider>,
  );
}

/** The text of the time of the last reply. */
const lastOf = (at: Date) => render({ lastMessageAt: at.toISOString() }).match(/<time[^>]*>([^<]*)</)?.[1];

describe("ChatThreadSummary", () => {
  test("names the thread, its replies and the members it does not show", () => {
    const html = render({});
    expect(html).toContain("Drill prep");
    expect(html).toContain("4 replies");
    expect(html).toContain("AL");
    expect(html).toContain("+3");
  });

  test("shows the day of a last reply that was not today, and its year when that was another one", () => {
    const now = new Date();
    const otherDay = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() === 5 ? 4 : 5, 15, 9));
    const month = otherDay.toLocaleString("en", { month: "short", timeZone: "UTC" });
    expect(lastOf(otherDay)).toMatch(new RegExp(`^last .*${month}`));
    expect(lastOf(otherDay)).not.toContain(String(now.getUTCFullYear()));
    expect(lastOf(new Date("2019-11-30T09:00:00Z"))).toMatch(/^last .*Nov.*2019/);
  });

  test("shows no last reply for a thread without one, and marks a closed thread", () => {
    const html = render({ messageCount: 0, status: "CLOSED" });
    expect(html).not.toContain("<time");
    expect(html).toContain("Closed");
  });
});
