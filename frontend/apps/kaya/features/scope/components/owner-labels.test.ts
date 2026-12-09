import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";

import { LOCALE, messages } from "@/lib/i18n/messages";

import { ownerLabel } from "./owner-labels";

const t = createTranslator({ locale: LOCALE, messages, namespace: "scope" });

describe("owner labels", () => {
  /** ownerLabel puts the word Pack before every pack's name. */
  test("a pack reads as a pack, whether a root or a child pack", () => {
    expect(ownerLabel(t, { name: "org" })).toBe("Pack org");
    expect(ownerLabel(t, { name: "kagi" })).toBe("Pack kagi");
  });
});
