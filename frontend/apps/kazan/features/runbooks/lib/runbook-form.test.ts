import { describe, expect, test } from "bun:test";
import {
  RUNBOOK_LINKS_MAX,
  RUNBOOK_STEPS_MAX,
  createRunbookFormSchema,
  runbookCreateRequestSchema,
  runbookSchema,
  type Runbook,
} from "../schemas";
import {
  emptyRunbookStep,
  runbookEditorName,
  runbookFormDefaults,
  runbookFormToRequest,
} from "./runbook-form";

const schema = createRunbookFormSchema((key) => key);

const step = (over: Partial<ReturnType<typeof emptyRunbookStep>> = {}) => ({
  title: "Find the restore point",
  instructions: "Read the earliest and latest restore time.",
  command: "",
  expectedOutcome: "Both times are printed.",
  ...over,
});

const runbook: Runbook = {
  id: "pb-1",
  key: "KRBK-01",
  number: 1,
  title: "Restore the database",
  description: null,
  steps: [
    {
      id: "st-1",
      title: "Restore",
      instructions: "Restore to scratch.",
      command: "az postgres flexible-server restore",
      expectedOutcome: "The server answers.",
    },
    {
      id: "st-2",
      title: "Check",
      instructions: "Count rows.",
      command: null,
      expectedOutcome: "Counts match.",
    },
  ],
  controls: [{ id: "ct-1", key: "KCTL-05", name: "Tested restores", outcome: "PASS" }],
  assets: [{ id: "as-1", key: "KAST-03", name: "Production database", criticality: "HIGH" }],
  updatedById: "u-1",
  updatedByFirstName: "Ada",
  updatedByLastName: "Lovelace",
  createdAt: "2026-12-08T10:00:00Z",
  updatedAt: "2026-12-08T11:00:00Z",
  version: 3,
};

/** No controls and no assets, as a new runbook starts. */
const noLinks = { controlIds: [], assetIds: [] };

/** A stored step as a request sends it: every field but the id. */
function withoutId(step: Runbook["steps"][number]) {
  return {
    title: step.title,
    instructions: step.instructions,
    command: step.command,
    expectedOutcome: step.expectedOutcome,
  };
}

describe("runbookFormDefaults", () => {
  test("starts a new runbook with one empty step, since it needs at least one", () => {
    expect(runbookFormDefaults()).toEqual({
      title: "",
      description: "",
      steps: [emptyRunbookStep()],
      controlIds: [],
      assetIds: [],
    });
  });

  test("fills the edit form from the runbook, a missing text as empty", () => {
    const values = runbookFormDefaults(runbook);
    expect(values.description).toBe("");
    expect(values.steps).toHaveLength(2);
    expect(values.steps[0]?.command).toBe("az postgres flexible-server restore");
    expect(values.steps[1]?.command).toBe("");
  });

  test("selects the stored controls and assets, so saving keeps the links", () => {
    const values = runbookFormDefaults(runbook);
    expect(values.controlIds).toEqual(["ct-1"]);
    expect(values.assetIds).toEqual(["as-1"]);
  });
});

describe("runbookFormToRequest", () => {
  test("sends an empty description and an empty command as null, the rest trimmed", () => {
    const values = schema.parse({
      title: "  Restore  ",
      description: "   ",
      steps: [step({ command: "  " }), step({ command: " pg_dump " })],
      ...noLinks,
    });
    const request = runbookFormToRequest(values);
    expect(request.title).toBe("Restore");
    expect(request.description).toBeNull();
    expect(request.steps.map((s) => s.command)).toEqual([null, "pg_dump"]);
    expect(runbookCreateRequestSchema.safeParse(request).success).toBe(true);
  });

  test("round-trips a stored runbook unchanged, without the step ids", () => {
    const request = runbookFormToRequest(schema.parse(runbookFormDefaults(runbook)));
    expect(request.steps).toEqual(runbook.steps.map(withoutId));
    expect(request.steps.every((s) => !("id" in s))).toBe(true);
    expect(request.description).toBeNull();
    expect(request.controlIds).toEqual(["ct-1"]);
    expect(request.assetIds).toEqual(["as-1"]);
  });

  test("always sends both link lists, empty when nothing is linked", () => {
    const request = runbookFormToRequest(
      schema.parse({ ...runbookFormDefaults(), title: "T", steps: [step()] })
    );
    expect(request).toMatchObject(noLinks);
    expect(runbookCreateRequestSchema.safeParse(request).success).toBe(true);
  });
});

describe("runbookSchema", () => {
  test("reads the id of every stored step", () => {
    const parsed = runbookSchema.parse(runbook);
    expect(parsed.steps.map((s) => s.id)).toEqual(["st-1", "st-2"]);
  });

  test("refuses a stored step without an id", () => {
    const steps = runbook.steps.map(withoutId);
    expect(runbookSchema.safeParse({ ...runbook, steps }).success).toBe(false);
  });

  test("reads the linked controls and assets", () => {
    const parsed = runbookSchema.parse(runbook);
    expect(parsed.controls.map((c) => c.key)).toEqual(["KCTL-05"]);
    expect(parsed.assets.map((a) => a.key)).toEqual(["KAST-03"]);
  });
});

describe("createRunbookFormSchema", () => {
  test("needs 1 to 50 steps", () => {
    const noSteps = schema.safeParse({ title: "T", description: "", steps: [], ...noLinks });
    expect(noSteps.success).toBe(false);
    expect(noSteps.error?.issues[0]?.message).toBe("errors.stepsRequired");

    const full = Array.from({ length: RUNBOOK_STEPS_MAX }, () => step());
    expect(schema.safeParse({ title: "T", description: "", steps: full, ...noLinks }).success).toBe(
      true
    );
    const tooMany = schema.safeParse({
      title: "T",
      description: "",
      steps: [...full, step()],
      ...noLinks,
    });
    expect(tooMany.error?.issues[0]?.message).toBe("errors.stepsTooMany");
  });

  test("needs a step title, instructions and an expected outcome, but no command", () => {
    const result = schema.safeParse({
      title: "T",
      description: "",
      steps: [step({ title: " ", instructions: "", expectedOutcome: "" })],
      ...noLinks,
    });
    expect(result.error?.issues.map((issue) => issue.message).sort()).toEqual([
      "errors.expectedOutcomeRequired",
      "errors.instructionsRequired",
      "errors.stepTitleRequired",
    ]);
  });

  test("refuses texts and link lists over the server's limits", () => {
    const result = schema.safeParse({
      title: "x".repeat(256),
      description: "x".repeat(20001),
      steps: [
        step({
          title: "x".repeat(256),
          instructions: "x".repeat(5001),
          command: "x".repeat(5001),
          expectedOutcome: "x".repeat(1001),
        }),
      ],
      controlIds: Array.from({ length: RUNBOOK_LINKS_MAX + 1 }, (_, i) => `ct-${i}`),
      assetIds: Array.from({ length: RUNBOOK_LINKS_MAX + 1 }, (_, i) => `as-${i}`),
    });
    expect(result.error?.issues.map((issue) => issue.message).sort()).toEqual([
      "errors.assetsTooMany",
      "errors.commandTooLong",
      "errors.controlsTooMany",
      "errors.descriptionTooLong",
      "errors.expectedOutcomeTooLong",
      "errors.instructionsTooLong",
      "errors.stepTitleTooLong",
      "errors.titleTooLong",
    ]);
  });
});

describe("runbookEditorName", () => {
  test("joins the known name parts and gives null without any", () => {
    expect(runbookEditorName(runbook)).toBe("Ada Lovelace");
    expect(runbookEditorName({ updatedByFirstName: "Ada", updatedByLastName: null })).toBe("Ada");
    expect(runbookEditorName({ updatedByFirstName: null, updatedByLastName: " " })).toBeNull();
  });
});
