import { describe, expect, test } from "bun:test";
import {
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
  updatedById: "u-1",
  updatedByFirstName: "Ada",
  updatedByLastName: "Lovelace",
  createdAt: "2026-12-08T10:00:00Z",
  updatedAt: "2026-12-08T11:00:00Z",
  version: 3,
};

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
    });
  });

  test("fills the edit form from the runbook, a missing text as empty", () => {
    const values = runbookFormDefaults(runbook);
    expect(values.description).toBe("");
    expect(values.steps).toHaveLength(2);
    expect(values.steps[0]?.command).toBe("az postgres flexible-server restore");
    expect(values.steps[1]?.command).toBe("");
  });
});

describe("runbookFormToRequest", () => {
  test("sends an empty description and an empty command as null, the rest trimmed", () => {
    const values = schema.parse({
      title: "  Restore  ",
      description: "   ",
      steps: [step({ command: "  " }), step({ command: " pg_dump " })],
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
});

describe("createRunbookFormSchema", () => {
  test("needs 1 to 50 steps", () => {
    const noSteps = schema.safeParse({ title: "T", description: "", steps: [] });
    expect(noSteps.success).toBe(false);
    expect(noSteps.error?.issues[0]?.message).toBe("errors.stepsRequired");

    const full = Array.from({ length: RUNBOOK_STEPS_MAX }, () => step());
    expect(schema.safeParse({ title: "T", description: "", steps: full }).success).toBe(true);
    const tooMany = schema.safeParse({ title: "T", description: "", steps: [...full, step()] });
    expect(tooMany.error?.issues[0]?.message).toBe("errors.stepsTooMany");
  });

  test("needs a step title, instructions and an expected outcome, but no command", () => {
    const result = schema.safeParse({
      title: "T",
      description: "",
      steps: [step({ title: " ", instructions: "", expectedOutcome: "" })],
    });
    expect(result.error?.issues.map((issue) => issue.message).sort()).toEqual([
      "errors.expectedOutcomeRequired",
      "errors.instructionsRequired",
      "errors.stepTitleRequired",
    ]);
  });

  test("refuses texts over the server's limits", () => {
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
    });
    expect(result.error?.issues.map((issue) => issue.message).sort()).toEqual([
      "errors.commandTooLong",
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
