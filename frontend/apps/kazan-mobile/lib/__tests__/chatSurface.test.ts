import { describe, expect, it } from "bun:test";
import type { UserMe, UserOrganization } from "@oba/shared/features/users/schema";

import { API_ROUTES } from "@/lib/apiRoutes";
import {
  chatOrganizationIds,
  chatRoutesFor,
  grantsChat,
  rememberChatOrganizations,
} from "@/lib/chatSurface";

function organization(overrides: Partial<UserOrganization> = {}): UserOrganization {
  return {
    id: "org-a",
    name: "Acme",
    role: "MEMBER",
    organizationStatus: "ACTIVE",
    apps: ["KAZAN", "CHAT"],
    ...overrides,
  };
}

function me(organizations: UserOrganization[]): UserMe {
  return {
    id: "user-1",
    createdAt: "2026-11-01T09:00:00Z",
    updatedAt: "2026-11-01T09:00:00Z",
    email: "ada@example.com",
    userStatus: "ACTIVE",
    profile: null,
    defaultOrganizationId: null,
    userPreferences: null,
    organizations,
    pendingInvitations: null,
  };
}

describe("chatOrganizationIds", () => {
  it("keeps the active organizations that grant Chat", () => {
    const user: UserMe = me([
      organization(),
      organization({ id: "org-kazan", apps: ["KAZAN"] }),
      organization({ id: "org-off", organizationStatus: "DISABLED" }),
      organization({ id: "org-old", apps: undefined }),
    ]);
    expect(chatOrganizationIds(user)).toEqual(["org-a"]);
    expect(chatOrganizationIds(undefined)).toEqual([]);
  });
});

describe("chatRoutesFor", () => {
  it("reads Chat holders on /chat and everyone else on /kazan/chat", () => {
    rememberChatOrganizations(
      me([organization(), organization({ id: "org-kazan", apps: ["KAZAN"] })])
    );

    expect(grantsChat("org-a")).toBe(true);
    expect(chatRoutesFor("org-a").channels).toBe("/chat/channels");
    expect(chatRoutesFor("org-kazan").channels).toBe("/kazan/chat/channels");
    expect(chatRoutesFor(null)).toBe(API_ROUTES.kazanChat);
  });

  it("follows the latest profile when Chat is taken away", () => {
    rememberChatOrganizations(me([organization()]));
    rememberChatOrganizations(me([organization({ apps: ["KAZAN"] })]));

    expect(chatRoutesFor("org-a")).toBe(API_ROUTES.kazanChat);
  });
});

describe("API_ROUTES chat surfaces", () => {
  it("keeps the Chat-only writes on /chat", () => {
    expect(API_ROUTES.chat.spaces).toBe("/chat/spaces");
    expect(API_ROUTES.chat.channel("c 1")).toBe("/chat/channels/c%201");
    expect(API_ROUTES.chat.direct).toBe("/chat/direct");
    expect(API_ROUTES.chat.forward("m1")).toBe("/chat/messages/m1/forward");
    expect(API_ROUTES.kazanChat.threadMessages("t1")).toBe("/kazan/chat/threads/t1/messages");
  });
});
