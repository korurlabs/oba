import { describe, expect, test } from "bun:test";
import {
  createPlaybookFormSchema,
  playbookCreateRequestSchema,
  PLAYBOOK_CONTROLS_MAX,
  PLAYBOOK_RUNBOOKS_MAX,
  type Playbook,
  type PlaybookFormInput,
} from "../schemas";
import { playbookEditorName, playbookFormDefaults, playbookFormToRequest } from "./playbook-form";

/** Each message is its own key, so a test reads which rule failed. */
const schema = createPlaybookFormSchema((key) => key);

function values(overrides: Partial<PlaybookFormInput> = {}): PlaybookFormInput {
  return {
    title: "Ransomware response",
    description: "",
    runbookIds: ["rb-1"],
    controlIds: [],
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

function runbookIds(count: number): string[] {
  return Array.from({ length: count }, (_, index) => `rb-${index}`);
}

const stored: Playbook = {
  id: "pb-1",
  key: "KPBK-02",
  number: 2,
  title: "Ransomware response",
  description: null,
  runbooks: [
    { runbookId: "rb-1", runbookKey: "KRBK-01", runbookTitle: "Restore" },
    { runbookId: "rb-2", runbookKey: "KRBK-02", runbookTitle: "Isolate hosts" },
  ],
  controls: [{ id: "ct-1", key: "KCTL-05", name: "Incident response", outcome: "PASS" }],
  assets: [{ id: "as-1", key: "KAST-03", name: "Production database", criticality: "HIGH" }],
  updatedById: "u-1",
  updatedByFirstName: "Ada",
  updatedByLastName: "Lovelace",
  createdAt: "2026-12-01T10:00:00Z",
  updatedAt: "2026-12-02T10:00:00Z",
  version: 3,
};

describe("playbook form schema", () => {
  test("accepts a playbook with one runbook", () => {
    expect(issues(values())).toEqual([]);
  });

  test("needs a title and at least one runbook", () => {
    expect(issues(values({ title: "  " }))).toEqual([
      { path: "title", message: "errors.titleRequired" },
    ]);
    expect(issues(values({ runbookIds: [] }))).toEqual([
      { path: "runbookIds", message: "errors.runbooksRequired" },
    ]);
  });

  test("takes at most twenty runbooks", () => {
    expect(issues(values({ runbookIds: runbookIds(PLAYBOOK_RUNBOOKS_MAX) }))).toEqual([]);
    expect(issues(values({ runbookIds: runbookIds(PLAYBOOK_RUNBOOKS_MAX + 1) }))).toEqual([
      { path: "runbookIds", message: "errors.runbooksTooMany" },
    ]);
  });

  test("takes at most fifty controls", () => {
    const controlIds = Array.from({ length: PLAYBOOK_CONTROLS_MAX + 1 }, (_, i) => `ct-${i}`);
    expect(issues(values({ controlIds: controlIds.slice(1) }))).toEqual([]);
    expect(issues(values({ controlIds }))).toEqual([
      { path: "controlIds", message: "errors.controlsTooMany" },
    ]);
  });
});

describe("playbook create request schema", () => {
  test("takes 1 to 20 runbooks, each once", () => {
    const body = { title: "Ransomware response", description: null, controlIds: [] };
    expect(playbookCreateRequestSchema.safeParse({ ...body, runbookIds: ["rb-1"] }).success).toBe(
      true
    );
    expect(playbookCreateRequestSchema.safeParse({ ...body, runbookIds: [] }).success).toBe(false);
    expect(
      playbookCreateRequestSchema.safeParse({ ...body, runbookIds: runbookIds(21) }).success
    ).toBe(false);
    expect(
      playbookCreateRequestSchema.safeParse({ ...body, runbookIds: ["rb-1", "rb-1"] }).success
    ).toBe(false);
  });

  test("requires the control list, which may be empty", () => {
    const body = { title: "Ransomware response", description: null, runbookIds: ["rb-1"] };
    expect(playbookCreateRequestSchema.safeParse(body).success).toBe(false);
    expect(playbookCreateRequestSchema.safeParse({ ...body, controlIds: [] }).success).toBe(true);
  });
});

describe("playbookFormDefaults", () => {
  test("a new playbook starts with no runbook chosen", () => {
    expect(playbookFormDefaults()).toEqual({
      title: "",
      description: "",
      runbookIds: [],
      controlIds: [],
    });
  });

  test("an edit selects the stored runbooks and controls, so saving keeps the links", () => {
    expect(playbookFormDefaults(stored)).toEqual({
      title: "Ransomware response",
      description: "",
      runbookIds: ["rb-1", "rb-2"],
      controlIds: ["ct-1"],
    });
  });
});

describe("playbookFormToRequest", () => {
  test("sends the chosen runbooks as runbookIds and an empty description as null", () => {
    const parsed = schema.parse(values({ runbookIds: ["rb-2", "rb-1"], controlIds: ["ct-1"] }));
    expect(playbookFormToRequest(parsed)).toEqual({
      title: "Ransomware response",
      description: null,
      runbookIds: ["rb-2", "rb-1"],
      controlIds: ["ct-1"],
    });
  });

  test("always sends the control list, empty when nothing is linked", () => {
    const request = playbookFormToRequest(schema.parse(values()));
    expect(request.controlIds).toEqual([]);
    expect(playbookCreateRequestSchema.safeParse(request).success).toBe(true);
  });

  test("sends a written description as it is", () => {
    const parsed = schema.parse(values({ description: "Contain first" }));
    expect(playbookFormToRequest(parsed).description).toBe("Contain first");
  });
});

describe("playbookEditorName", () => {
  test("joins the known parts of the name, or gives null without one", () => {
    expect(playbookEditorName(stored)).toBe("Ada Lovelace");
    expect(playbookEditorName({ updatedByFirstName: "Ada", updatedByLastName: null })).toBe("Ada");
    expect(playbookEditorName({ updatedByFirstName: " ", updatedByLastName: null })).toBeNull();
  });
});
