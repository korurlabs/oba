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
  lastApprovedChange,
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

describe("last approved change", () => {
  const review = (reviewerId: string, decision: "APPROVE" | "COMMENT", createdAt: string) => ({
    id: `r-${reviewerId}-${createdAt}`,
    versionId: "v-7",
    reviewerId,
    decision,
    createdAt,
  });

  /** An open or rejected version never reached the repositories, so the line skips it. */
  test("skips versions that are not approved and takes the newest approved one", () => {
    const change = lastApprovedChange([
      entry({ versionId: "v-9", number: 9, status: "IN_REVIEW", decidedAt: null }),
      entry({ versionId: "v-8", number: 8, status: "REJECTED", decidedAt: "2026-12-19T09:00:00Z" }),
      entry({ number: 7, status: "SUPERSEDED", decidedAt: "2026-12-18T09:00:00Z" }),
      entry({ versionId: "v-6", number: 6, decidedAt: "2026-12-01T09:00:00Z" }),
    ]);
    expect(change?.entry.number).toBe(7);
    expect(change?.decidedAt).toBe("2026-12-18T09:00:00Z");
  });

  /** The approver is the reviewer of the newest approval; a comment does not approve. */
  test("names the reviewer of the newest approval", () => {
    const change = lastApprovedChange([
      entry({
        decidedAt: "2026-12-18T09:00:00Z",
        reviews: [
          review("u-2", "APPROVE", "2026-12-18T08:00:00Z"),
          review("u-3", "APPROVE", "2026-12-18T08:30:00Z"),
          review("u-4", "COMMENT", "2026-12-18T08:45:00Z"),
        ],
      }),
    ]);
    expect(change?.approverId).toBe("u-3");
  });

  /** A seeded version is approved without a review, so it names no approver. */
  test("names no approver without an approving review, and nothing without an approved version", () => {
    expect(
      lastApprovedChange([entry({ source: "SEED", decidedAt: "2026-12-18T09:00:00Z" })])?.approverId
    ).toBeNull();
    expect(lastApprovedChange([entry({ status: "APPROVED", decidedAt: null })])).toBeNull();
    expect(lastApprovedChange([])).toBeNull();
  });
});
