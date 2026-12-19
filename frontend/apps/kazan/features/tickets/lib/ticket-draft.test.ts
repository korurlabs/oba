import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { consumeTicketDraft, saveTicketDraft } from "./ticket-draft";
import type { TicketFormValues } from "../schemas";

const store = new Map<string, string>();
const originalWindow = (globalThis as { window?: unknown }).window;

beforeEach(() => {
  store.clear();
  (globalThis as { window?: unknown }).window = {
    sessionStorage: {
      getItem: (key: string) => store.get(key) ?? null,
      setItem: (key: string, value: string) => void store.set(key, value),
      removeItem: (key: string) => void store.delete(key),
    },
  };
});

afterEach(() => {
  (globalThis as { window?: unknown }).window = originalWindow;
});

const values = {
  title: "Half typed",
  type: "FEATURE",
  dueDate: null,
} as unknown as TicketFormValues;
const createOnBoard = {
  mode: "create",
  boardId: "board-1",
  ticketId: null,
  parentId: null,
} as const;

describe("ticket draft kind", () => {
  test("a generic draft does not replay into a drill form on the same board", () => {
    saveTicketDraft({ ...createOnBoard, kind: null }, values);

    expect(consumeTicketDraft({ ...createOnBoard, kind: "drill" })).toBeNull();
  });

  test("a drill draft replays into the drill form it came from", () => {
    saveTicketDraft({ ...createOnBoard, kind: "drill" }, values);

    expect(consumeTicketDraft({ ...createOnBoard, kind: "drill" })?.title).toBe("Half typed");
  });
});
