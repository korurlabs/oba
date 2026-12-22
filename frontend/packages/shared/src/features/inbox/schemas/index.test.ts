import { describe, expect, test } from "bun:test";

import { InboxNotificationKind, inboxNotificationSchema, type InboxNotification } from "./index";

const row: InboxNotification = {
  id: "11111111-1111-1111-1111-111111111111",
  app: "KAZAN",
  kind: "TICKET_ASSIGNED",
  subject: "OBA-1 Fix the login page",
  path: "/boards/b-1?ticket=t-1",
  actor: { id: "22222222-2222-2222-2222-222222222222", displayName: "Ada Lovelace" },
  createdAt: "2026-03-01T10:15:30Z",
  readAt: "2026-03-01T12:00:00+02:00",
};

describe("inboxNotificationSchema", () => {
  test("parses a full row", () => {
    expect(inboxNotificationSchema.parse(row)).toEqual(row);
  });

  test.each([
    ["a null actor", { actor: null }],
    ["a null display name", { actor: { id: row.id, displayName: null } }],
    ["a null read time", { readAt: null }],
    ["a kind this client does not know", { kind: "SOMETHING_NEW" }],
    ["an app this client does not know", { app: "NEW_APP" }],
  ])("parses a row with %s", (_name, change) => {
    const changed = { ...row, ...change };

    expect(inboxNotificationSchema.parse(changed)).toEqual(changed);
  });

  test.each(["createdAt", "readAt"])("refuses a %s without a zone", (field) => {
    const result = inboxNotificationSchema.safeParse({ ...row, [field]: "2026-03-01T10:15:30" });

    expect(result.error?.issues.map((issue) => issue.path)).toEqual([[field]]);
  });
});

describe("InboxNotificationKind", () => {
  test("holds the four kinds this client has a text for", () => {
    expect(InboxNotificationKind).toEqual({
      TICKET_ASSIGNED: "TICKET_ASSIGNED",
      CHAT_MENTION: "CHAT_MENTION",
      REVIEW_REQUESTED: "REVIEW_REQUESTED",
      MENTIONED: "MENTIONED",
    });
  });
});
