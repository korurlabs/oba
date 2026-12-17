import { describe, expect, test } from "bun:test";
import type { PipelineStage, RelationListItem } from "../schemas";
import {
  daysSinceUpdate,
  filterByOwner,
  openPipeline,
  signalRelations,
  summarizeStages,
  winRate,
} from "./battlefield-overview";

const NOW = new Date("2026-12-17T12:00:00Z");

function lead(
  id: string,
  stage: PipelineStage,
  overrides: Partial<RelationListItem> = {}
): RelationListItem {
  return {
    id,
    name: `Relation ${id}`,
    website: null,
    type: "LEAD",
    stage,
    owner: { id: "user-1", name: "Merthan" },
    mainPersonContactName: null,
    mainPersonContactEmail: null,
    mainBusinessContactEmail: null,
    expectedValue: null,
    campaignId: null,
    updatedAt: "2026-12-16T12:00:00Z",
    ...overrides,
  };
}

function customer(id: string, stage: PipelineStage, overrides: Partial<RelationListItem> = {}) {
  return lead(id, stage, { type: "CUSTOMER", ...overrides });
}

describe("summarizeStages", () => {
  test("every stage has a summary, an empty one with zero count and no value", () => {
    const summaries = summarizeStages([], NOW);

    expect([...summaries.keys()]).toEqual([
      "NEW",
      "QUALIFIED",
      "CONTACTED",
      "WARM",
      "PROPOSAL",
      "CLOSED",
      "DIRECT",
      "LOST",
      "PARKED",
    ]);
    expect(summaries.get("WARM")).toEqual({
      stage: "WARM",
      count: 0,
      value: null,
      quiet: 0,
      unowned: 0,
    });
  });

  test("counts per stage and sums values to the cent", () => {
    const summaries = summarizeStages(
      [
        lead("1", "WARM", { expectedValue: 0.1 }),
        lead("2", "WARM", { expectedValue: 0.2 }),
        lead("3", "WARM"),
        lead("4", "NEW", { expectedValue: 1000 }),
      ],
      NOW
    );

    expect(summaries.get("WARM")?.count).toBe(3);
    expect(summaries.get("WARM")?.value).toBe(0.3);
    expect(summaries.get("NEW")?.value).toBe(1000);
  });

  test("a stage where nobody is priced has a null value, not zero", () => {
    const summaries = summarizeStages([lead("1", "PROPOSAL"), lead("2", "PROPOSAL")], NOW);

    expect(summaries.get("PROPOSAL")?.count).toBe(2);
    expect(summaries.get("PROPOSAL")?.value).toBeNull();
  });

  test("a relation without a stage is in no summary", () => {
    const stageless = { ...lead("1", "NEW"), stage: null };
    const summaries = summarizeStages([stageless], NOW);

    expect([...summaries.values()].every((summary) => summary.count === 0)).toBe(true);
  });

  test("a lead is quiet from exactly 14 days without a change", () => {
    const summaries = summarizeStages(
      [
        lead("1", "CONTACTED", { updatedAt: "2026-12-03T13:00:00Z" }),
        lead("2", "CONTACTED", { updatedAt: "2026-12-03T12:00:00Z" }),
        lead("3", "CONTACTED", { updatedAt: "2026-11-01T12:00:00Z" }),
      ],
      NOW
    );

    expect(summaries.get("CONTACTED")?.quiet).toBe(2);
  });

  test("leads without an owner are counted as unowned", () => {
    const summaries = summarizeStages(
      [lead("1", "QUALIFIED", { owner: null }), lead("2", "QUALIFIED")],
      NOW
    );

    expect(summaries.get("QUALIFIED")?.unowned).toBe(1);
  });

  test("customers and lost or parked leads are never quiet or unowned", () => {
    const old = { owner: null, updatedAt: "2026-01-01T00:00:00Z" };
    const summaries = summarizeStages(
      [
        customer("1", "CLOSED", old),
        customer("2", "DIRECT", old),
        lead("3", "LOST", old),
        lead("4", "PARKED", old),
      ],
      NOW
    );

    for (const stage of ["CLOSED", "DIRECT", "LOST", "PARKED"] as const) {
      expect(summaries.get(stage)?.count).toBe(1);
      expect(summaries.get(stage)?.quiet).toBe(0);
      expect(summaries.get(stage)?.unowned).toBe(0);
    }
  });
});

describe("openPipeline", () => {
  test("sums only the open stages, to the cent", () => {
    const summaries = summarizeStages(
      [
        lead("1", "NEW", { expectedValue: 0.1 }),
        lead("2", "PROPOSAL", { expectedValue: 0.2 }),
        lead("3", "WARM"),
        customer("4", "CLOSED", { expectedValue: 5000 }),
        lead("5", "LOST", { expectedValue: 700 }),
        lead("6", "PARKED", { expectedValue: 300 }),
      ],
      NOW
    );

    expect(openPipeline(summaries)).toEqual({ count: 3, value: 0.3 });
  });

  test("has a null value when no open lead is priced", () => {
    const summaries = summarizeStages(
      [lead("1", "NEW"), customer("2", "CLOSED", { expectedValue: 5000 })],
      NOW
    );

    expect(openPipeline(summaries)).toEqual({ count: 1, value: null });
  });

  test("is zero leads and no value on an empty battlefield", () => {
    expect(openPipeline(summarizeStages([], NOW))).toEqual({ count: 0, value: null });
  });
});

describe("winRate", () => {
  test("is null when nothing was won or lost", () => {
    expect(winRate(summarizeStages([lead("1", "WARM")], NOW))).toBeNull();
  });

  test("is 1 when leads were only won", () => {
    expect(winRate(summarizeStages([customer("1", "CLOSED")], NOW))).toBe(1);
  });

  test("is 0 when leads were only lost", () => {
    expect(winRate(summarizeStages([lead("1", "LOST")], NOW))).toBe(0);
  });

  test("is won against won plus lost, ignoring direct customers and parked leads", () => {
    const summaries = summarizeStages(
      [
        customer("1", "CLOSED"),
        customer("2", "CLOSED"),
        customer("3", "CLOSED"),
        lead("4", "LOST"),
        customer("5", "DIRECT"),
        lead("6", "PARKED"),
      ],
      NOW
    );

    expect(winRate(summaries)).toBe(0.75);
  });
});

function ids(relations: readonly RelationListItem[]): string[] {
  return relations.map((relation) => relation.id);
}

describe("signalRelations", () => {
  /** The deals closest to money come first; one nobody priced cannot be ranked, so it goes last. */
  test("hot lists warm and proposal leads by value, the unpriced last", () => {
    const hot = signalRelations(
      [
        lead("1", "WARM"),
        lead("2", "PROPOSAL", { expectedValue: 100 }),
        lead("3", "WARM", { expectedValue: 900 }),
        lead("4", "CONTACTED", { expectedValue: 5000 }),
        customer("5", "CLOSED", { expectedValue: 9000 }),
      ],
      "hot",
      NOW
    );

    expect(ids(hot)).toEqual(["3", "2", "1"]);
  });

  /** The lead going coldest is pushed first, and the 14-day boundary matches the tile count. */
  test("quiet lists leads untouched for 14 days or more, oldest first", () => {
    const quiet = signalRelations(
      [
        lead("1", "NEW", { updatedAt: "2026-12-03T13:00:00Z" }),
        lead("2", "NEW", { updatedAt: "2026-12-03T12:00:00Z" }),
        lead("3", "WARM", { updatedAt: "2026-10-01T12:00:00Z" }),
        lead("4", "QUALIFIED", { updatedAt: "2026-11-20T12:00:00Z" }),
      ],
      "quiet",
      NOW
    );

    expect(ids(quiet)).toEqual(["3", "4", "2"]);
  });

  /** An unowned deal with the most money at stake is claimed first. */
  test("unowned lists leads without an owner by value, the unpriced last", () => {
    const unowned = signalRelations(
      [
        lead("1", "NEW", { owner: null }),
        lead("2", "WARM", { owner: null, expectedValue: 50 }),
        lead("3", "PROPOSAL", { owner: null, expectedValue: 700 }),
        lead("4", "WARM", { expectedValue: 9000 }),
      ],
      "unowned",
      NOW
    );

    expect(ids(unowned)).toEqual(["3", "2", "1"]);
  });

  /** Customers and leads nobody works any more need no push. */
  test("quiet and unowned ignore customers and lost or parked leads", () => {
    const old = { owner: null, updatedAt: "2026-01-01T00:00:00Z", expectedValue: 10 };
    const relations = [
      customer("1", "CLOSED", old),
      customer("2", "DIRECT", old),
      lead("3", "LOST", old),
      lead("4", "PARKED", old),
      lead("5", "NEW", old),
    ];

    expect(ids(signalRelations(relations, "quiet", NOW))).toEqual(["5"]);
    expect(ids(signalRelations(relations, "unowned", NOW))).toEqual(["5"]);
    expect(ids(signalRelations(relations, "hot", NOW))).toEqual([]);
  });
});

describe("filterByOwner", () => {
  const relations = [
    lead("1", "NEW"),
    lead("2", "NEW", { owner: { id: "user-2", name: "Bob" } }),
    lead("3", "NEW", { owner: null }),
  ];

  /** One salesperson's deals, nobody's deals, or everyone's. */
  test("keeps one owner's relations, the unowned for none, and all for null", () => {
    expect(ids(filterByOwner(relations, "user-2"))).toEqual(["2"]);
    expect(ids(filterByOwner(relations, "none"))).toEqual(["3"]);
    expect(ids(filterByOwner(relations, null))).toEqual(["1", "2", "3"]);
    expect(ids(filterByOwner(relations, "user-9"))).toEqual([]);
  });
});

describe("daysSinceUpdate", () => {
  /** The age label counts whole days, so 13 days and 23 hours still reads 13 days. */
  test("counts whole days since the last change", () => {
    expect(daysSinceUpdate(lead("1", "NEW", { updatedAt: "2026-12-03T13:00:00Z" }), NOW)).toBe(13);
    expect(daysSinceUpdate(lead("1", "NEW", { updatedAt: "2026-12-03T12:00:00Z" }), NOW)).toBe(14);
  });
});
