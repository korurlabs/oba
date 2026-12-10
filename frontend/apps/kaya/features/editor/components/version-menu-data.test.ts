import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import type { FileHistoryResponse } from "@/features/changes/schemas";
import en from "@/locales/en.json";

import {
  decisionText,
  historyEmptyText,
  historyEntriesOf,
  historyEntryTitle,
  historyTarget,
} from "./version-menu-data";

// The real English messages, so each text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "editor.history" });

function entry(values: Partial<FileHistoryResponse>): FileHistoryResponse {
  return {
    versionId: "v-7",
    number: 7,
    status: "APPROVED",
    source: "MANUAL",
    change: "MODIFIED",
    sha256: "s",
    current: false,
    proposedBy: "user-1",
    reviews: [],
    ...values,
  };
}

describe("version menu", () => {
  /** historyEntryTitle names a version by its number, status and change. */
  test("names each entry by number, state and change", () => {
    expect(historyEntryTitle(t, entry({}))).toBe("Version 7, approved, changed");
    expect(historyEntryTitle(t, entry({ status: "IN_REVIEW", change: "ADDED" }))).toBe(
      "Version 7, in review, added"
    );
  });

  /** historyEmptyText says why a fully loaded history offers nothing to choose. */
  test("says when there is nothing to choose", () => {
    expect(historyEmptyText(t, [], true)).toBe("No version of this file is known yet.");
    expect(historyEmptyText(t, [entry({})], true)).toBe("Only version 7 holds this file.");
    expect(historyEmptyText(t, [entry({}), entry({ number: 6 })], true)).toBeNull();
  });

  /** historyEmptyText stays silent while older pages of the history are still to load. */
  test("says nothing about an empty or single history while older pages are left", () => {
    expect(historyEmptyText(t, [], false)).toBeNull();
    expect(historyEmptyText(t, [entry({})], false)).toBeNull();
  });

  test("lists the entries of every loaded page, newest first", () => {
    const pages = [
      { success: true, data: [entry({ versionId: "v-30", number: 30 })] },
      { success: true, data: [] },
      { success: true, data: [entry({ versionId: "v-3", number: 3 })] },
    ];
    expect(historyEntriesOf(pages).map((each: FileHistoryResponse) => each.number)).toEqual([
      30, 3,
    ]);
  });

  test("opens the current version and a draft live, any other read-only", () => {
    expect(historyTarget(entry({ current: true }))).toBe("current");
    expect(historyTarget(entry({ status: "DRAFT" }))).toBe("draft");
    expect(historyTarget(entry({ status: "REJECTED" }))).toBe("older");
  });
});

describe("decisionText", () => {
  /** decisionText calls an approved or superseded version approved and a draft sent back. */
  test("an approved or superseded version was approved; a draft was sent back", () => {
    expect(decisionText(t, entry({ decidedAt: "t" }))).toBe("Approved");
    expect(decisionText(t, entry({ status: "SUPERSEDED", decidedAt: "t" }))).toBe("Approved");
    expect(decisionText(t, entry({ status: "DRAFT", decidedAt: "t" }))).toBe("Sent back");
  });

  /** decisionText gives nothing for a version without a decision time. */
  test("no decision time, no decision", () => {
    expect(decisionText(t, entry({ decidedAt: null }))).toBeNull();
    expect(decisionText(t, entry({ status: "IN_REVIEW" }))).toBeNull();
  });
});
