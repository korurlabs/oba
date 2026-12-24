import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { QueryClientProvider, type QueryClient } from "@tanstack/react-query";
import type { ReactElement } from "react";

import { ApiError } from "../../../api/axios";
import { makeQueryClient } from "../../../providers/query-client";
import { cleanup, renderLive, type Screen } from "../../../testing/live-render";
import type { MentionKey, MentionTargetParams } from "../schemas";
import { MENTION_KEYS } from "./query-keys";

// The API module is a recorder; the hooks, the debounce and the query cache
// with the defaults of the apps are real.
type Answer = { success: boolean; data?: unknown };
type Sent = { organizationId: string; body: unknown };

let mentionedInSent: Sent[];
let targetsSent: Sent[];
let resolveSent: { organizationId: string; body: MentionKey[] }[];
let mentionedInAnswer: () => Promise<Answer>;
let targetsAnswer: (organizationId: string, params: MentionTargetParams) => Promise<Answer>;
let resolveAnswer: (items: MentionKey[]) => Promise<Answer>;

const actualApi = { ...(await import("../api")) };

mock.module("../api", () => ({
  ...actualApi,
  listMentionedIn: (organizationId: string, target: MentionKey) => {
    mentionedInSent.push({ organizationId, body: target });
    return mentionedInAnswer();
  },
  listMentionTargets: (organizationId: string, params: MentionTargetParams) => {
    targetsSent.push({ organizationId, body: params });
    return targetsAnswer(organizationId, params);
  },
  resolveMentions: (organizationId: string, items: MentionKey[]) => {
    resolveSent.push({ organizationId, body: items });
    return resolveAnswer(items);
  },
}));

afterAll(() => {
  mock.module("../api", () => actualApi);
});

const { useMentionedIn, useMentionTargets, useResolveMentions } = await import("./use-mentions");

const ID = "11111111-1111-1111-1111-111111111111";

let client: QueryClient;
let mentionedIn: ReturnType<typeof useMentionedIn>;
let targets: ReturnType<typeof useMentionTargets>;
let resolved: ReturnType<typeof useResolveMentions>;

function keepMentionedIn(next: typeof mentionedIn) {
  mentionedIn = next;
}
function keepTargets(next: typeof targets) {
  targets = next;
}
function keepResolved(next: typeof resolved) {
  resolved = next;
}

// A query re-renders its reader only for the properties read while rendering,
// so each probe reads the ones the tests look at.
function MentionedInProbe({ organizationId, id }: { organizationId: string; id: string }) {
  const query = useMentionedIn(organizationId, "TICKET", id);
  keepMentionedIn(query);
  return <p>{JSON.stringify([query.data, query.isError, query.fetchStatus])}</p>;
}

function TargetsProbe({
  organizationId,
  params,
}: {
  organizationId: string;
  params: MentionTargetParams;
}) {
  const query = useMentionTargets(organizationId, params);
  keepTargets(query);
  return <p>{JSON.stringify([query.data, query.isError, query.fetchStatus])}</p>;
}

function ResolveProbe({
  organizationId,
  items,
}: {
  organizationId: string;
  items: readonly MentionKey[];
}) {
  const query = useResolveMentions(organizationId, items);
  keepResolved(query);
  return <p>{JSON.stringify([query.data, query.isError, query.fetchStatus])}</p>;
}

function tree(probe: ReactElement) {
  return <QueryClientProvider client={client}>{probe}</QueryClientProvider>;
}

async function mount(probe: ReactElement): Promise<Screen> {
  const screen = await renderLive(tree(probe));
  await screen.settle();
  return screen;
}

function search(params: MentionTargetParams, organizationId = "org-a") {
  return <TargetsProbe organizationId={organizationId} params={params} />;
}

/** Waits past the debounce in real time, then lets the answer arrive. */
async function passDebounce(screen: Screen) {
  await screen.act(() => new Promise<void>((resolve) => setTimeout(resolve, 300)));
  await screen.settle();
}

function row(label: string) {
  return { type: "TICKET", id: ID, label, app: "KAZAN", path: "/tickets/1" };
}

function keyAt(index: number): MentionKey {
  return { type: "TICKET", id: `00000000-0000-0000-0000-${String(index).padStart(12, "0")}` };
}

beforeEach(() => {
  client = makeQueryClient();
  mentionedInSent = [];
  targetsSent = [];
  resolveSent = [];
  mentionedInAnswer = async () => ({ success: true, data: [] });
  targetsAnswer = async (organizationId, params) => ({
    success: true,
    data: [row(`${organizationId} ${params.search}`)],
  });
  resolveAnswer = async (items) => ({ success: true, data: items });
});

afterEach(async () => {
  await cleanup();
  client.clear();
});

describe("useMentionedIn", () => {
  test("holds the unwrapped rows under the organization and the item", async () => {
    const rows = [{ source: row("Fix the login"), mentionedAt: "2026-01-01T10:00:00Z" }];
    mentionedInAnswer = async () => ({ success: true, data: rows });

    await mount(<MentionedInProbe organizationId="org-a" id={ID} />);

    expect(mentionedIn.data as unknown).toEqual(rows);
    expect(client.getQueryData<unknown>(MENTION_KEYS.mentionedIn("org-a", "TICKET", ID))).toEqual(
      rows
    );
    expect(mentionedInSent).toEqual([
      { organizationId: "org-a", body: { type: "TICKET", id: ID } },
    ]);
  });

  test("is an error, not an empty list, when the answer holds no data", async () => {
    mentionedInAnswer = async () => ({ success: true });

    await mount(<MentionedInProbe organizationId="org-a" id={ID} />);

    expect(mentionedIn.isError).toBe(true);
    expect(mentionedIn.data).toBeUndefined();
  });

  test.each([
    { name: "an organization", organizationId: "", id: ID },
    { name: "an id", organizationId: "org-a", id: "" },
  ])("sends no request without $name", async ({ organizationId, id }) => {
    await mount(<MentionedInProbe organizationId={organizationId} id={id} />);

    expect(mentionedInSent).toEqual([]);
    expect(mentionedIn.fetchStatus).toBe("idle");
  });
});

describe("useMentionTargets", () => {
  test("sends one request, for the last text, once the typing pauses", async () => {
    const screen = await mount(search({ search: "" }));

    await screen.rerender(tree(search({ search: "ab" })));
    await screen.rerender(tree(search({ search: "abc" })));
    await screen.rerender(tree(search({ search: "abcd" })));
    await screen.settle();
    expect(targetsSent).toEqual([]);

    await passDebounce(screen);
    expect(targetsSent).toEqual([{ organizationId: "org-a", body: { search: "abcd" } }]);
    expect(targets.data as unknown).toEqual([row("org-a abcd")]);
  });

  test("waits for the pause again when typing goes on after an answer", async () => {
    const screen = await mount(search({ search: "abcd" }));

    await screen.rerender(tree(search({ search: "abcde" })));
    await screen.rerender(tree(search({ search: "abcdef" })));
    await screen.settle();
    expect(targetsSent).toHaveLength(1);
    expect(targets.data as unknown).toEqual([row("org-a abcd")]);

    await passDebounce(screen);
    expect(targetsSent.map((sent) => sent.body)).toEqual([
      { search: "abcd" },
      { search: "abcdef" },
    ]);
    expect(targets.data as unknown).toEqual([row("org-a abcdef")]);
  });

  test.each([
    { name: "one character", text: "a" },
    { name: "one character between spaces", text: " a " },
    { name: "101 characters", text: "a".repeat(101) },
  ])("sends no request for $name", async ({ text }) => {
    const screen = await mount(search({ search: "" }));

    await screen.rerender(tree(search({ search: text })));
    await passDebounce(screen);

    expect(targetsSent).toEqual([]);
    expect(targets.fetchStatus).toBe("idle");
    expect(targets.isLoading).toBe(false);
  });

  test("sends no request without an organization", async () => {
    await mount(search({ search: "abcd" }, ""));

    expect(targetsSent).toEqual([]);
    expect(targets.fetchStatus).toBe("idle");
  });

  test("is an error, not an empty list, when the answer holds no data", async () => {
    targetsAnswer = async () => ({ success: true });

    await mount(search({ search: "abcd" }));

    expect(targets.isError).toBe(true);
    expect(targets.data).toBeUndefined();
  });

  test("drops the results at once when the text is cleared", async () => {
    const screen = await mount(search({ search: "abcd" }));
    expect(targets.data as unknown).toEqual([row("org-a abcd")]);

    await screen.rerender(tree(search({ search: "" })));

    expect(targets.data).toBeUndefined();
    expect(targetsSent).toHaveLength(1);
  });

  test("sends trimmed text, sorted unique types and the amount", async () => {
    await mount(search({ search: "  abcd ", types: ["USER", "TICKET", "USER"], amount: 5 }));

    expect(targetsSent).toEqual([
      { organizationId: "org-a", body: { search: "abcd", types: ["TICKET", "USER"], amount: 5 } },
    ]);
  });

  test("sends an empty list of types as undefined", async () => {
    await mount(search({ search: "abcd", types: [] }));

    expect(targetsSent).toHaveLength(1);
    expect((targetsSent[0]?.body as MentionTargetParams).types).toBeUndefined();
  });

  test("sends no second request for the same types in another order", async () => {
    const screen = await mount(search({ search: "abcd", types: ["USER", "TICKET"] }));

    await screen.rerender(tree(search({ search: "abcd", types: ["TICKET", "USER"] })));
    await passDebounce(screen);

    expect(targetsSent).toHaveLength(1);
    expect(targets.data as unknown).toEqual([row("org-a abcd")]);
  });

  test("requests again after a switch of organization, without showing the old rows", async () => {
    const screen = await mount(search({ search: "abcd" }));
    expect(targets.data as unknown).toEqual([row("org-a abcd")]);

    let release: (answer: Answer) => void = () => undefined;
    targetsAnswer = () =>
      new Promise<Answer>((resolve) => {
        release = resolve;
      });
    await screen.rerender(tree(search({ search: "abcd" }, "org-b")));

    expect(targetsSent.map((sent) => sent.organizationId)).toEqual(["org-a", "org-b"]);
    expect(targets.data).toBeUndefined();

    release({ success: true, data: [row("org-b abcd")] });
    await screen.settle();
    expect(targets.data as unknown).toEqual([row("org-b abcd")]);
  });
});

describe("useResolveMentions", () => {
  test.each<{ name: string; items: MentionKey[] }>([
    { name: "no items", items: [] },
    { name: "only items that cannot be sent", items: [{ type: "TICKET", id: "OBA-1" }] },
  ])("sends no request for $name", async ({ items }) => {
    await mount(<ResolveProbe organizationId="org-a" items={items} />);

    expect(resolveSent).toEqual([]);
    expect(resolved.fetchStatus).toBe("idle");
  });

  test("sends no request without an organization", async () => {
    await mount(<ResolveProbe organizationId="" items={[keyAt(1)]} />);

    expect(resolveSent).toEqual([]);
    expect(resolved.fetchStatus).toBe("idle");
  });

  test("sends one request, with each item once, for duplicates", async () => {
    await mount(<ResolveProbe organizationId="org-a" items={[keyAt(1), keyAt(1)]} />);

    expect(resolveSent).toEqual([{ organizationId: "org-a", body: [keyAt(1)] }]);
    expect(resolved.data as unknown).toEqual([keyAt(1)]);
  });

  test("sends 101 items as 100 and then 1, and joins the answers in order", async () => {
    const items = Array.from({ length: 101 }, (_, index) => keyAt(index));
    let pending = 0;
    let mostPending = 0;
    resolveAnswer = async (part) => {
      pending += 1;
      mostPending = Math.max(mostPending, pending);
      await Promise.resolve();
      pending -= 1;
      return { success: true, data: part };
    };

    await mount(<ResolveProbe organizationId="org-a" items={items} />);

    expect(resolveSent.map((sent) => sent.body)).toEqual([items.slice(0, 100), items.slice(100)]);
    expect(mostPending).toBe(1);
    expect(resolved.data as unknown).toEqual(items);
  });

  test.each<{ name: string; lastAnswer: () => Answer }>([
    {
      name: "fails",
      lastAnswer: () => {
        throw new Error("The server refused.");
      },
    },
    { name: "holds no data", lastAnswer: () => ({ success: true }) },
  ])("is an error when the answer to one of the requests $name", async ({ lastAnswer }) => {
    const items = Array.from({ length: 101 }, (_, index) => keyAt(index));
    resolveAnswer = async (part) =>
      part.length === 1 ? lastAnswer() : { success: true, data: part };

    await mount(<ResolveProbe organizationId="org-a" items={items} />);

    expect(resolved.isError).toBe(true);
    expect(resolved.data).toBeUndefined();
  });
});

// The lists below are named by letter, such as "org-a/B": the list of one item, B.
// Each label also holds the round it was answered in, so an old one is recognised.
describe("useResolveMentions with several lists", () => {
  type Outcome = "answer" | "hold" | number;

  let outcomes: Record<string, Outcome>;
  let held: Record<string, (outcome: Outcome) => void>;
  let round: number;
  let shown: Record<string, { labels: string[] | undefined; query: typeof resolved }>;
  let screen: Screen | null;

  const asked = () => resolveSent.map((sent) => nameOf(sent.organizationId, sent.body));

  function nameOf(organizationId: string, items: readonly MentionKey[]) {
    return `${organizationId}/${String.fromCharCode(64 + Number(items[0]?.id.slice(-12)))}`;
  }

  function answerOf(name: string, outcome: Outcome): Answer {
    if (typeof outcome === "number") {
      throw new ApiError("The server refused.", { status: outcome });
    }
    return { success: true, data: [row(`${name} ${round}`)] };
  }

  function keepShown(reader: string, query: typeof resolved) {
    shown[reader] = { labels: query.data?.map((target) => target.label), query };
  }

  function Reader({ reader, list }: { reader: string; list: string }) {
    const [organizationId = "", letter = ""] = list.split("/");
    const query = useResolveMentions(organizationId, [keyAt(letter.charCodeAt(0) - 64)]);
    keepShown(reader, query);
    return <p>{JSON.stringify([query.data, query.isError, query.fetchStatus])}</p>;
  }

  /** Mounts, moves or unmounts the readers so that exactly these lists are read. */
  async function read(lists: Record<string, string>) {
    const readers = tree(
      <>
        {Object.entries(lists).map(([reader, list]) => (
          <Reader key={reader} reader={reader} list={list} />
        ))}
      </>
    );
    shown = {};
    if (screen === null) {
      screen = await renderLive(readers);
    } else {
      await screen.rerender(readers);
    }
    await screen.settle();
  }

  async function release(list: string, outcome: Outcome = "answer") {
    held[list]?.(outcome);
    await screen?.settle();
  }

  /** Asks again for the list of a mounted reader, and gets this outcome. */
  async function refetch(reader: string, list: string, outcome: Outcome) {
    outcomes[list] = outcome;
    await screen?.act(async () => void (await shown[reader]?.query.refetch()));
    await screen?.settle();
  }

  const labels = (reader = "one") => shown[reader]?.labels;

  beforeEach(() => {
    outcomes = {};
    held = {};
    round = 1;
    shown = {};
    screen = null;
    resolveAnswer = async (items) => {
      const name = nameOf(resolveSent.at(-1)?.organizationId ?? "", items);
      const outcome = outcomes[name] ?? "answer";
      return answerOf(
        name,
        outcome === "hold"
          ? await new Promise<Outcome>((resolve) => {
              held[name] = resolve;
            })
          : outcome
      );
    };
  });

  test("keeps the earlier answer while other items load, and holds none after a failure", async () => {
    outcomes["org-a/B"] = "hold";
    await read({ one: "org-a/A" });
    await read({ one: "org-a/B" });
    expect(labels()).toEqual(["org-a/A 1"]);
    expect(shown.one?.query.isPlaceholderData).toBe(true);

    await release("org-a/B", 500);
    expect(labels()).toBeUndefined();
    expect(shown.one?.query.isError).toBe(true);
  });

  test("never shows the answer of another organization, also not from a placeholder", async () => {
    outcomes = { "org-a/B": "hold", "org-b/B": "hold" };
    await read({ one: "org-a/A" });
    await read({ one: "org-a/B" });
    expect(labels()).toEqual(["org-a/A 1"]);

    await read({ one: "org-b/B" });
    expect(labels()).toBeUndefined();
    await release("org-b/B");
    expect(labels()).toEqual(["org-b/B 1"]);
  });

  test("a failure that is no refusal keeps the earlier answer for the next items", async () => {
    outcomes = { "org-a/B": 500, "org-a/C": "hold" };
    await read({ one: "org-a/A" });
    await read({ one: "org-a/B" });
    await read({ one: "org-a/C" });

    expect(labels()).toEqual(["org-a/A 1"]);
    expect(client.getQueryData(MENTION_KEYS.resolveRefusals("org-a"))).toBeUndefined();
  });

  describe.each([401, 403])("after a %d", (status) => {
    test("a refusal of other items hides the earlier answer until the next one", async () => {
      outcomes = { "org-a/B": status, "org-a/C": "hold" };
      await read({ one: "org-a/A" });
      await read({ one: "org-a/B" });
      expect(labels()).toBeUndefined();

      await read({ one: "org-a/C" });
      expect(labels()).toBeUndefined();
      expect(shown.one?.query.isPending).toBe(true);
      await release("org-a/C");
      expect(labels()).toEqual(["org-a/C 1"]);
    });

    test("a refusal of the same items hides their answer, also for the next items", async () => {
      outcomes["org-a/C"] = "hold";
      await read({ one: "org-a/A" });
      await refetch("one", "org-a/A", status);
      expect(labels()).toBeUndefined();
      expect(shown.one?.query.isError).toBe(true);

      await read({ one: "org-a/C" });
      expect(labels()).toBeUndefined();
    });

    test("a refusal in one list takes away the placeholder another list shows", async () => {
      outcomes["org-a/B"] = "hold";
      await read({ one: "org-a/A", two: "org-a/C" });
      await read({ one: "org-a/B", two: "org-a/C" });
      expect(labels("one")).toEqual(["org-a/A 1"]);

      await refetch("two", "org-a/C", status);
      expect(labels("one")).toBeUndefined();
    });

    test("a success for other items does not bring an old answer back", async () => {
      await read({ one: "org-a/A" });
      await refetch("one", "org-a/A", status);
      await read({ one: "org-a/C" });
      expect(labels()).toEqual(["org-a/C 1"]);

      outcomes["org-a/A"] = "hold";
      round = 2;
      await read({ one: "org-a/A" });
      expect(labels()).toBeUndefined();
      await release("org-a/A");
      expect(labels()).toEqual(["org-a/A 2"]);
    });

    test.each([
      { name: "a refusal of the same items and a success", refused: "org-a/A", next: "org-a/C" },
      // Nothing marked the answer as stale here, so only its count makes the new mount ask.
      { name: "only a refusal of other items", refused: "org-a/B", next: null },
    ])("a new mount asks again for a fresh answer after $name", async ({ refused, next }) => {
      await read({ one: "org-a/A" });
      await read({ one: refused });
      await refetch("one", refused, status);
      if (next !== null) await read({ one: next });
      await read({});
      resolveSent = [];

      outcomes["org-a/A"] = "hold";
      await read({ two: "org-a/A" });

      expect(labels("two")).toBeUndefined();
      expect(asked()).toEqual(["org-a/A"]);
    });

    test("another reader of the old answer gets no placeholder from it", async () => {
      await read({ one: "org-a/A", two: "org-a/A" });
      expect(labels("two")).toEqual(["org-a/A 1"]);
      await refetch("one", "org-a/A", status);
      outcomes = { "org-a/A": "hold", "org-a/D": "hold" };
      await read({ one: "org-a/C", two: "org-a/A" });
      expect(labels()).toEqual(["org-a/C 1"]);
      expect(labels("two")).toBeUndefined();

      await read({ one: "org-a/C", two: "org-a/D" });
      expect(labels("two")).toBeUndefined();
    });

    test("hides the labels of every list, and a success makes the other ask again once", async () => {
      await read({ one: "org-a/A", two: "org-a/B" });
      expect(labels("two")).toEqual(["org-a/B 1"]);
      await refetch("one", "org-a/A", status);
      expect(labels("one")).toBeUndefined();
      expect(labels("two")).toBeUndefined();

      resolveSent = [];
      round = 2;
      await read({ one: "org-a/C", two: "org-a/B" });
      expect(asked()).toEqual(["org-a/C", "org-a/B"]);
      expect(labels("one")).toEqual(["org-a/C 2"]);
      expect(labels("two")).toEqual(["org-a/B 2"]);
    });

    test("a list that was refused itself and holds no answer asks again once", async () => {
      outcomes["org-a/B"] = status;
      await read({ one: "org-a/A", two: "org-a/B" });
      expect(shown.two?.query.isError).toBe(true);

      outcomes = {};
      resolveSent = [];
      await read({ one: "org-a/C", two: "org-a/B" });
      expect(asked()).toEqual(["org-a/C", "org-a/B"]);
      expect(labels("two")).toEqual(["org-a/B 1"]);
    });

    test("another success does not start a running request a second time", async () => {
      await read({ one: "org-a/A", two: "org-a/B" });
      await refetch("one", "org-a/A", status);
      resolveSent = [];
      round = 2;
      outcomes["org-a/B"] = "hold";
      await read({ one: "org-a/C", two: "org-a/B" });
      await read({ one: "org-a/D", two: "org-a/B" });
      expect(asked()).toEqual(["org-a/C", "org-a/B", "org-a/D"]);

      await release("org-a/B");
      expect(asked()).toHaveLength(3);
      expect(labels("two")).toEqual(["org-a/B 2"]);
    });

    test("does not loop when the server accepts one list and keeps refusing the other", async () => {
      outcomes["org-a/B"] = status;
      await read({ one: "org-a/A", two: "org-a/B" });
      resolveSent = [];
      await read({ one: "org-a/C", two: "org-a/B" });
      for (let wait = 0; wait < 5; wait += 1) await screen?.settle();

      expect(asked()).toEqual(["org-a/C", "org-a/B"]);
      expect(labels("one")).toBeUndefined();
      expect(labels("two")).toBeUndefined();
    });

    test("another organization keeps its labels and sends no request", async () => {
      await read({ one: "org-a/A", other: "org-b/A" });
      resolveSent = [];
      await refetch("one", "org-a/A", status);
      await read({ one: "org-a/C", other: "org-b/A" });

      expect(labels("other")).toEqual(["org-b/A 1"]);
      expect(asked()).toEqual(["org-a/A", "org-a/C"]);
    });

    test("an answer asked for before the refusal shows nothing", async () => {
      outcomes = { "org-a/A": "hold", "org-a/B": status };
      await read({ one: "org-a/A", two: "org-a/B" });
      await release("org-a/A");

      expect(shown.one?.query.isSuccess).toBe(true);
      expect(labels("one")).toBeUndefined();
      expect(asked()).toEqual(["org-a/A", "org-a/B"]);
    });

    test("the count outlives every reader", async () => {
      // As in a browser: without a window, React Query would keep every entry for good.
      const { queries } = client.getDefaultOptions();
      client.setDefaultOptions({ queries: { ...queries, gcTime: 5 * 60 * 1000 } });
      await read({ one: "org-a/A" });
      await refetch("one", "org-a/A", status);
      await read({});

      const refusalsKey = MENTION_KEYS.resolveRefusals("org-a");
      expect(client.getQueryCache().find({ queryKey: refusalsKey })?.gcTime).toBe(Infinity);
      outcomes["org-a/A"] = "hold";
      await read({ one: "org-a/A" });
      expect(client.getQueryData<number>(refusalsKey)).toBe(1);
      expect(labels()).toBeUndefined();
    });
  });
});
