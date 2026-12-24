import { describe, expect, test } from "bun:test";

import en from "../../../locales/en.json";
import { InboxNotificationKindSchema } from "../schemas";
import { notificationMessage } from "./notification-message";

const ACTOR_ID = "11111111-1111-1111-1111-111111111111";

function actorNamed(displayName: string | null) {
  return { id: ACTOR_ID, displayName };
}

describe("notificationMessage", () => {
  test.each(InboxNotificationKindSchema.options)("has its own text for %s", (kind) => {
    expect(notificationMessage({ kind, actor: actorNamed("Ada"), subject: "Release" })).toEqual({
      key: `kinds.${kind}`,
      actor: "Ada",
      subject: "Release",
    });
    expect(en.inbox.kinds).toHaveProperty(kind);
  });

  test("uses the generic text for an unknown kind", () => {
    expect(
      notificationMessage({ kind: "NEW_KIND", actor: actorNamed("Ada"), subject: "Ada" })
    ).toEqual({ key: "kinds.OTHER", actor: "Ada", subject: "Ada" });
  });

  test.each([
    ["a missing actor", null],
    ["an actor without a name", actorNamed(null)],
    ["an actor with a blank name", actorNamed("  ")],
  ])("has no actor name for %s", (_case, actor) => {
    // A blank subject must not count as equal to the missing name.
    expect(notificationMessage({ kind: "CHAT_MENTION", actor, subject: " " })).toEqual({
      key: "kinds.CHAT_MENTION",
      actor: null,
      subject: " ",
    });
  });

  test.each(["CHAT_MENTION", "REVIEW_REQUESTED"] as const)(
    "uses the direct message text for %s when the subject is the actor's name",
    (kind) => {
      const message = notificationMessage({
        kind,
        actor: actorNamed(" Ada "),
        subject: "Ada  ",
      });

      expect(message.key).toBe(`direct.${kind}`);
      expect(message.actor).toBe("Ada");
      expect(en.inbox.direct).toHaveProperty(kind);
    }
  );

  test("keeps the ticket text when the subject is the actor's name", () => {
    expect(
      notificationMessage({ kind: "TICKET_ASSIGNED", actor: actorNamed("Ada"), subject: "Ada" }).key
    ).toBe("kinds.TICKET_ASSIGNED");
  });
});
