import { describe, expect, test } from "bun:test";
import { chatPersonTone } from "./chat-person-tone";

describe("chatPersonTone", () => {
  test("a person keeps one colour", () => {
    expect(chatPersonTone("6f1c")).toEqual(chatPersonTone("6f1c"));
  });

  test("a group of people is spread over all the colours", () => {
    const avatars = Array.from({ length: 50 }, (_, index) => chatPersonTone(`user-${index}`).avatar);
    expect(new Set(avatars).size).toBe(5);
  });
});
