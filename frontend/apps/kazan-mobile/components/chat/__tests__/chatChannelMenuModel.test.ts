import { describe, expect, it } from "bun:test";

import {
  chatChannelContentHidden,
  chatChannelDeleteMessageKey,
  chatChannelErrorKey,
  chatChannelGoneExpected,
  chatChannelManageActions,
  chatChannelMenuActions,
  chatChannelPurposeChoices,
  chatChannelReadable,
  chatChannelUpdateChanged,
  chatChannelUpdateDraft,
  chatChannelUpdateRequest,
  chatChannelUpdateValid,
  type ChatChannelDraft,
  type ChatChannelMenuActionId,
  type ChatChannelRemovalState,
} from "@/components/chat/chatChannelMenuModel";
import { CHAT_CHANNEL_NAME_MAX, ChatChannelPurpose } from "@/lib/schemas/chat";

import { CHANNEL_ID, chatChannel } from "./chatFixtures";

const ROLES: readonly (string | null)[] = ["OWNER", "ADMIN", "MEMBER", "GUEST", null];

/** The menu each case expects, written out the way the web app's channel menu lists it. */
function expectedMenu(role: string | null, member: boolean): ChatChannelMenuActionId[] {
  const manager: boolean = role === "OWNER" || role === "ADMIN";
  const ids: ChatChannelMenuActionId[] = [];
  if (member || manager) ids.push("members", "pins");
  if (manager) ids.push("create", "change", "delete");
  return ids;
}

describe("chatChannelMenuActions", () => {
  for (const role of ROLES) {
    for (const member of [true, false]) {
      it(`${role ?? "loading"}, reader of the space ${member}`, () => {
        expect(chatChannelMenuActions(chatChannel({ member }), role)).toEqual(
          expectedMenu(role, member)
        );
      });
    }
  }

  it("lists an admin's menu in the web menu's order, Delete last", () => {
    expect(chatChannelMenuActions(chatChannel(), "ADMIN")).toEqual([
      "members",
      "pins",
      "create",
      "change",
      "delete",
    ]);
  });

  it("gives an admin outside the space Members and Pinned, since admins read every space", () => {
    expect(chatChannelMenuActions(chatChannel({ member: false }), "OWNER")).toContain("pins");
  });

  it("gives a reader outside the space and without a manager role nothing", () => {
    expect(chatChannelMenuActions(chatChannel({ member: false }), "MEMBER")).toEqual([]);
  });
});

describe("chatChannelReadable", () => {
  it("opens a channel for the readers of its space, whatever their role", () => {
    for (const role of ROLES) {
      expect(chatChannelReadable(chatChannel({ member: true }), role)).toBe(true);
    }
  });

  it("opens a channel of another space for owners and admins only", () => {
    const outside = chatChannel({ member: false });
    expect(ROLES.filter((role) => chatChannelReadable(outside, role))).toEqual(["OWNER", "ADMIN"]);
  });
});

describe("chatChannelManageActions", () => {
  const purposes: readonly ChatChannelPurpose[] = [
    ChatChannelPurpose.DAILY_UPDATES,
    ChatChannelPurpose.PULL_REQUESTS,
  ];

  it("gives owners and admins New, Change and Delete on a purpose channel, in the web's order", () => {
    for (const purpose of purposes) {
      for (const role of ["OWNER", "ADMIN"]) {
        expect(chatChannelManageActions(chatChannel({ purpose }), role)).toEqual([
          "create",
          "change",
          "delete",
        ]);
      }
    }
  });

  it("gives members, guests and a loading role nothing to manage", () => {
    for (const role of ["MEMBER", "GUEST", null]) {
      expect(chatChannelManageActions(chatChannel(), role)).toEqual([]);
    }
  });
});

describe("chatChannelGoneExpected", () => {
  const idle: ChatChannelRemovalState = { removingId: null, leaving: false };

  it("expects no loss while nothing is being deleted", () => {
    expect(chatChannelGoneExpected(idle, CHANNEL_ID)).toBe(false);
  });

  it("expects the shown channel's loss from the moment its delete is sent", () => {
    expect(chatChannelGoneExpected({ removingId: CHANNEL_ID, leaving: false }, CHANNEL_ID)).toBe(
      true
    );
  });

  it("does not expect the loss of a channel other than the one being removed", () => {
    expect(chatChannelGoneExpected({ removingId: "other", leaving: false }, CHANNEL_ID)).toBe(
      false
    );
  });

  it("keeps expecting it once the screen is closing", () => {
    expect(chatChannelGoneExpected({ removingId: null, leaving: true }, CHANNEL_ID)).toBe(true);
  });
});

describe("chatChannelContentHidden", () => {
  const sending: ChatChannelRemovalState = { removingId: CHANNEL_ID, leaving: false };
  const idle: ChatChannelRemovalState = { removingId: null, leaving: false };

  it("keeps the channel on screen while the request is on the way and the list still has it", () => {
    expect(chatChannelContentHidden(sending, CHANNEL_ID, chatChannel())).toBe(false);
  });

  it("hides the not-found state when a refresh drops the channel before the delete answers", () => {
    expect(chatChannelContentHidden(sending, CHANNEL_ID, undefined)).toBe(true);
  });

  it("keeps a channel the reader only reads as an owner or admin while its delete is on the way", () => {
    expect(chatChannelContentHidden(sending, CHANNEL_ID, chatChannel({ member: false }))).toBe(
      false
    );
  });

  it("shows a loss the reader did not cause, and one after a refused request", () => {
    expect(chatChannelContentHidden(idle, CHANNEL_ID, undefined)).toBe(false);
    expect(chatChannelContentHidden(idle, CHANNEL_ID, chatChannel({ member: false }))).toBe(false);
  });

  it("shows the loss of another channel while one is being removed", () => {
    expect(
      chatChannelContentHidden({ removingId: "other", leaving: false }, CHANNEL_ID, undefined)
    ).toBe(false);
  });

  it("hides everything once the screen is closing", () => {
    expect(
      chatChannelContentHidden({ removingId: null, leaving: true }, CHANNEL_ID, chatChannel())
    ).toBe(true);
  });
});

describe("chatChannelDeleteMessageKey", () => {
  it("says which posts stop reaching the chat, per purpose", () => {
    expect(chatChannelDeleteMessageKey(ChatChannelPurpose.GENERAL)).toBe("chatChannelDeleteBody");
    expect(chatChannelDeleteMessageKey(ChatChannelPurpose.DAILY_UPDATES)).toBe(
      "chatChannelDeleteBodyDailyUpdates"
    );
    expect(chatChannelDeleteMessageKey(ChatChannelPurpose.PULL_REQUESTS)).toBe(
      "chatChannelDeleteBodyPullRequests"
    );
  });
});

function draft(overrides: Partial<ChatChannelDraft> = {}): ChatChannelDraft {
  return {
    name: "release",
    purpose: ChatChannelPurpose.GENERAL,
    spaceId: null,
    spaceGroupId: null,
    ...overrides,
  };
}

describe("chatChannelUpdateRequest", () => {
  const channel = chatChannel();

  it("sends the name, the purpose and the place, and no visibility or members", () => {
    expect(chatChannelUpdateRequest(channel, draft())).toEqual({
      name: "release",
      purpose: ChatChannelPurpose.GENERAL,
      spaceId: null,
      spaceGroupId: null,
      topic: null,
      version: 3,
    });
  });

  it("moves a general channel and keeps its topic, which the full update would clear", () => {
    const grouped = chatChannel({ spaceId: "s1", spaceGroupId: "g1", topic: "Releases" });
    const request = chatChannelUpdateRequest(grouped, draft({ spaceId: "s2", spaceGroupId: "g2" }));
    expect(request).toMatchObject({ spaceId: "s2", spaceGroupId: "g2", version: 3 });
    expect(request.topic).toBe("Releases");
  });

  it("sends no group when a grouped channel leaves it", () => {
    const grouped = chatChannel({ spaceId: "s1", spaceGroupId: "g1" });
    expect(chatChannelUpdateRequest(grouped, draft({ spaceId: "s1" }))).toMatchObject({
      spaceId: "s1",
      spaceGroupId: null,
    });
  });

  it("sends no place for a channel with a purpose", () => {
    const request = chatChannelUpdateRequest(
      channel,
      draft({ purpose: ChatChannelPurpose.DAILY_UPDATES, spaceId: "s1", spaceGroupId: "g1" })
    );
    expect(request).toMatchObject({ spaceId: null, spaceGroupId: null });
  });

  it("trims the name", () => {
    expect(chatChannelUpdateRequest(channel, draft({ name: "  release  " })).name).toBe("release");
  });
});

describe("chatChannelUpdateDraft", () => {
  it("starts from the channel's values", () => {
    expect(
      chatChannelUpdateDraft(
        chatChannel({
          name: "updates",
          purpose: ChatChannelPurpose.DAILY_UPDATES,
          spaceId: "s1",
          spaceGroupId: "g1",
        })
      )
    ).toEqual({
      name: "updates",
      purpose: ChatChannelPurpose.DAILY_UPDATES,
      spaceId: "s1",
      spaceGroupId: "g1",
    });
  });

  it("starts with no place for a channel the server sent without one", () => {
    expect(chatChannelUpdateDraft(chatChannel())).toMatchObject({
      spaceId: null,
      spaceGroupId: null,
    });
  });
});

describe("chatChannelUpdateValid", () => {
  it("needs a name of 1 to 80 characters after trimming", () => {
    expect(chatChannelUpdateValid(draft({ name: "   " }))).toBe(false);
    expect(chatChannelUpdateValid(draft({ name: "a".repeat(CHAT_CHANNEL_NAME_MAX) }))).toBe(true);
    expect(chatChannelUpdateValid(draft({ name: "a".repeat(CHAT_CHANNEL_NAME_MAX + 1) }))).toBe(
      false
    );
  });
});

describe("chatChannelPurposeChoices", () => {
  it("offers every purpose for a new channel", () => {
    expect(chatChannelPurposeChoices()).toEqual([
      ChatChannelPurpose.GENERAL,
      ChatChannelPurpose.DAILY_UPDATES,
      ChatChannelPurpose.PULL_REQUESTS,
    ]);
  });

  it("keeps a General channel General", () => {
    expect(chatChannelPurposeChoices(chatChannel())).toEqual([ChatChannelPurpose.GENERAL]);
  });

  it("lets a purpose channel swap only to the other purpose", () => {
    expect(
      chatChannelPurposeChoices(chatChannel({ purpose: ChatChannelPurpose.PULL_REQUESTS }))
    ).toEqual([ChatChannelPurpose.DAILY_UPDATES, ChatChannelPurpose.PULL_REQUESTS]);
  });
});

describe("chatChannelUpdateChanged", () => {
  const initial: ChatChannelDraft = draft();

  it("is false for the values the sheet opened with", () => {
    expect(chatChannelUpdateChanged(initial, draft())).toBe(false);
    expect(chatChannelUpdateChanged(initial, draft({ name: " release " }))).toBe(false);
  });

  it("is true for a changed name or purpose", () => {
    expect(chatChannelUpdateChanged(initial, draft({ name: "rel" }))).toBe(true);
    expect(
      chatChannelUpdateChanged(initial, draft({ purpose: ChatChannelPurpose.PULL_REQUESTS }))
    ).toBe(true);
  });

  it("is true for another space or group", () => {
    expect(chatChannelUpdateChanged(initial, draft({ spaceId: "s2" }))).toBe(true);
    expect(chatChannelUpdateChanged(initial, draft({ spaceGroupId: "g1" }))).toBe(true);
  });
});

describe("chatChannelErrorKey", () => {
  it("names the web app's text for each refusal it explains", () => {
    expect(chatChannelErrorKey("KAZ_STA_016")).toBe("chatChannelErrorPurposeTaken");
    expect(chatChannelErrorKey("KAZ_VAL_044")).toBe("chatChannelErrorMemberNotActive");
    expect(chatChannelErrorKey("KAZ_NOT_015")).toBe("chatChannelErrorNotFound");
    expect(chatChannelErrorKey("ORG_SEC_003")).toBe("chatChannelErrorNotAllowed");
    expect(chatChannelErrorKey("APP_VAL_002")).toBe("chatChannelErrorNoChatAccess");
  });

  it("leaves any other code to the server's message", () => {
    expect(chatChannelErrorKey("KAZ_VAL_051")).toBeNull();
    expect(chatChannelErrorKey("KAZ_STA_017")).toBeNull();
    expect(chatChannelErrorKey("GEN_VAL_001")).toBeNull();
    expect(chatChannelErrorKey(undefined)).toBeNull();
  });
});
