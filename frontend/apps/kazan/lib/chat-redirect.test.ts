import { describe, expect, test } from "bun:test";
import { movedToChatUrl } from "./chat-redirect";

const CHAT = "https://chat.example.com";
const moved = (address: string) => movedToChatUrl(new URL(address, "https://kazan.example.com"), CHAT);

describe("movedToChatUrl", () => {
  test("sends the chat screens to the same path in Chat", () => {
    expect(moved("/chats")).toBe(`${CHAT}/chats`);
    expect(moved("/chats/general")).toBe(`${CHAT}/chats/general`);
  });

  test("keeps the locale prefix and the query", () => {
    expect(moved("/nl/chats/general")).toBe(`${CHAT}/nl/chats/general`);
    expect(moved("/tr/chats?tab=a&jump=m-1")).toBe(`${CHAT}/tr/chats?tab=a&jump=m-1`);
  });

  test("leaves a link that names a channel by ID to Kazan's own page", () => {
    expect(moved("/chats?channelId=c-1&jump=m-1")).toBeNull();
    expect(moved("/nl/chats?channelId=c-1")).toBeNull();
    expect(moved("/chats/general?channelId=c-1")).toBe(`${CHAT}/chats/general?channelId=c-1`);
  });

  test("leaves the screens Kazan still serves", () => {
    expect(moved("/")).toBeNull();
    expect(moved("/nl")).toBeNull();
    expect(moved("/daily-updates")).toBeNull();
    expect(moved("/pull-requests/new")).toBeNull();
    expect(moved("/chatsx")).toBeNull();
    expect(moved("/board/ops/chats")).toBeNull();
  });
});
