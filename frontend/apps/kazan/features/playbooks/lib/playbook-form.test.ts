import { describe, expect, test } from "bun:test";
import {
  createPlaybookFormSchema,
  PLAYBOOK_RUNBOOKS_MAX,
  type Playbook,
  type PlaybookFormInput,
} from "../schemas";
import {
  emptyPlaybookEntry,
  playbookEditorName,
  playbookFormDefaults,
  playbookFormToRequest,
} from "./playbook-form";

/** Each message is its own key, so a test reads which rule failed. */
const schema = createPlaybookFormSchema((key) => key);

function entry(runbookId: string, condition = "When the alert names the database") {
  return { runbookId, condition };
}

function values(overrides: Partial<PlaybookFormInput> = {}): PlaybookFormInput {
  return {
    title: "Ransomware response",
    description: "",
    runbooks: [entry("rb-1")],
    ...overrides,
  };
}

function issues(input: PlaybookFormInput): { path: string; message: string }[] {
  const result = schema.safeParse(input);
  if (result.success) return [];
  return result.error.issues.map((issue) => ({
    path: issue.path.join("."),
    message: issue.message,
  }));
}

const stored: Playbook = {
  id: "pb-1",
  key: "KPBK-02",
  number: 2,
  title: "Ransomware response",
  description: null,
  runbooks: [
    {
      id: "e-1",
      runbookId: "rb-2",
      runbookKey: "KRBK-02",
      runbookTitle: "Isolate hosts",
      condition: "Always first",
    },
    {
      id: "e-2",
      runbookId: "rb-1",
      runbookKey: "KRBK-01",
      runbookTitle: "Restore",
      condition: "Once hosts are clean",
    },
  ],
  updatedById: "u-1",
  updatedByFirstName: "Ada",
  updatedByLastName: "Lovelace",
  createdAt: "2026-12-01T10:00:00Z",
  updatedAt: "2026-12-02T10:00:00Z",
  version: 3,
};

describe("playbook form schema", () => {
  test("accepts a playbook with one runbook and a condition", () => {
    expect(issues(values())).toEqual([]);
  });

  test("needs a title, at least one runbook, a chosen runbook and a condition per row", () => {
    expect(issues(values({ title: "  " }))).toEqual([
      { path: "title", message: "errors.titleRequired" },
    ]);
    expect(issues(values({ runbooks: [] }))).toEqual([
      { path: "runbooks", message: "errors.runbooksRequired" },
    ]);
    expect(issues(values({ runbooks: [entry("", " ")] }))).toEqual([
      { path: "runbooks.0.runbookId", message: "errors.runbookRequired" },
      { path: "runbooks.0.condition", message: "errors.conditionRequired" },
    ]);
  });

  test("takes at most twenty runbooks", () => {
    const full = Array.from({ length: PLAYBOOK_RUNBOOKS_MAX }, (_, index) => entry(`rb-${index}`));
    expect(issues(values({ runbooks: full }))).toEqual([]);
    expect(issues(values({ runbooks: [...full, entry("rb-extra")] }))).toEqual([
      { path: "runbooks", message: "errors.runbooksTooMany" },
    ]);
  });

  test("marks a runbook listed twice on the row that repeats it", () => {
    expect(issues(values({ runbooks: [entry("rb-1"), entry("rb-2"), entry("rb-1")] }))).toEqual([
      { path: "runbooks.2.runbookId", message: "errors.runbookDuplicate" },
    ]);
  });
});

describe("playbookFormDefaults", () => {
  test("a new playbook starts with one empty entry", () => {
    expect(playbookFormDefaults()).toEqual({
      title: "",
      description: "",
      runbooks: [emptyPlaybookEntry()],
    });
  });

  test("an edit keeps the stored order of the runbooks and their conditions", () => {
    expect(playbookFormDefaults(stored)).toEqual({
      title: "Ransomware response",
      description: "",
      runbooks: [entry("rb-2", "Always first"), entry("rb-1", "Once hosts are clean")],
    });
  });
});

describe("playbookFormToRequest", () => {
  test("sends the entries in the order shown and an empty description as null", () => {
    const parsed = schema.parse(
      values({ runbooks: [entry("rb-2", " Always first "), entry("rb-1")] })
    );
    expect(playbookFormToRequest(parsed)).toEqual({
      title: "Ransomware response",
      description: null,
      runbooks: [entry("rb-2", "Always first"), entry("rb-1")],
    });
  });

  test("sends a written description as it is", () => {
    const parsed = schema.parse(values({ description: "Files are encrypted" }));
    expect(playbookFormToRequest(parsed).description).toBe("Files are encrypted");
  });
});

describe("playbookEditorName", () => {
  test("joins the known parts of the name, or gives null without one", () => {
    expect(playbookEditorName(stored)).toBe("Ada Lovelace");
    expect(playbookEditorName({ updatedByFirstName: "Ada", updatedByLastName: null })).toBe("Ada");
    expect(playbookEditorName({ updatedByFirstName: " ", updatedByLastName: null })).toBeNull();
  });
});
