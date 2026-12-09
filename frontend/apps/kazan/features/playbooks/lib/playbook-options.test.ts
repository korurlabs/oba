import { describe, expect, test } from "bun:test";
import { playbookLabel, playbookOptions } from "./playbook-options";

const live = [
  { id: "pb-1", key: "KPBK-01", title: "Lost region" },
  { id: "pb-2", key: "KPBK-02", title: "Ransomware response" },
];

describe("playbookOptions", () => {
  test("lists every live playbook by key and title", () => {
    expect(playbookOptions(live, null, "Deleted playbook")).toEqual([
      { value: "pb-1", label: "KPBK-01 · Lost region" },
      { value: "pb-2", label: "KPBK-02 · Ransomware response" },
    ]);
  });

  test("keeps the stored playbook first and once, even before the list loads", () => {
    const stored = { playbookId: "pb-2", playbookKey: "KPBK-02", playbookTitle: "Ransomware" };
    expect(playbookOptions([], stored, "Deleted playbook")).toEqual([
      { value: "pb-2", label: "KPBK-02 · Ransomware" },
    ]);
    expect(playbookOptions(live, stored, "Deleted playbook").map((option) => option.value)).toEqual(
      ["pb-2", "pb-1"]
    );
  });

  test("names a stored playbook that was deleted since", () => {
    const stored = { playbookId: "pb-9", playbookKey: null, playbookTitle: null };
    expect(playbookOptions(live, stored, "Deleted playbook")[0]).toEqual({
      value: "pb-9",
      label: "Deleted playbook",
    });
  });
});

describe("playbookLabel", () => {
  test("joins what is known", () => {
    expect(playbookLabel({ key: "KPBK-01", title: null })).toBe("KPBK-01");
    expect(playbookLabel({ key: null, title: null })).toBe("");
  });
});
