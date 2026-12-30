import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import { memberName } from "./member-name";
import en from "@/locales/en.json";

// The real English messages, as the app's provider gives them to the helpers.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "memberName" });

describe("memberName", () => {
  /** A known member reads by name, one who left as a former member and no user as unknown. */
  test("a user who left is a former member", () => {
    const members = new Map([["u1", "Ada"]]);
    expect(memberName(t, "u1", members)).toBe("Ada");
    expect(memberName(t, "u9", members)).toBe("A former member");
    expect(memberName(t, null, members)).toBe("Unknown");
  });
});
