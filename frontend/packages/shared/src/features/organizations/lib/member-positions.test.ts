import { describe, expect, test } from "bun:test";
import { MemberPositionSchema, type MemberPosition } from "../schemas";
import {
  formatMemberPositions,
  memberPositionOptions,
  memberPositionShortLabel,
} from "./member-positions";
import en from "../../../locales/en.json";
import nl from "../../../locales/nl.json";
import tr from "../../../locales/tr.json";

const t = (key: MemberPosition) => en.memberPositions[key];

describe("memberPositionShortLabel", () => {
  test("names a C-level position and the DPO by the abbreviation", () => {
    expect(memberPositionShortLabel("CISO", t)).toBe("CISO");
    expect(memberPositionShortLabel("DPO", t)).toBe("DPO");
  });

  test("names every other position by its full name", () => {
    expect(memberPositionShortLabel("INTERNAL_AUDITOR", t)).toBe("Internal Auditor");
  });
});

describe("formatMemberPositions", () => {
  test("joins the positions with commas, in the given order", () => {
    expect(formatMemberPositions(["CTO", "CISO", "SECURITY_ENGINEER"], t)).toBe(
      "CTO, CISO, Security Engineer"
    );
  });

  test("gives an empty string for a person without positions", () => {
    expect(formatMemberPositions([], t)).toBe("");
  });
});

describe("memberPositionOptions", () => {
  test("offers every position with its full name, in enum order", () => {
    const options = memberPositionOptions(t);
    expect(options.map((option) => option.value)).toEqual([...MemberPositionSchema.options]);
    expect(options[0]).toEqual({ value: "CEO", label: "Chief Executive Officer (CEO)" });
  });
});

describe("memberPositions messages", () => {
  test("name every position in every language", () => {
    for (const messages of [en, nl, tr]) {
      expect(Object.keys(messages.memberPositions).sort()).toEqual(
        [...MemberPositionSchema.options].sort()
      );
    }
  });
});
