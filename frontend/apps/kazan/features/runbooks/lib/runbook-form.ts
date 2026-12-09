import type {
  Runbook,
  RunbookCreateRequest,
  RunbookFormInput,
  RunbookFormValues,
} from "../schemas";

type RunbookFormStep = RunbookFormInput["steps"][number];

/** An empty step, as the editor adds it. */
export function emptyRunbookStep(): RunbookFormStep {
  return { title: "", instructions: "", command: "", expectedOutcome: "" };
}

/**
 * Form values of the create dialog, which starts with one empty step since a
 * runbook needs at least one, or of the edit dialog for `runbook`.
 */
export function runbookFormDefaults(runbook?: Runbook): RunbookFormInput {
  if (!runbook) {
    return { title: "", description: "", steps: [emptyRunbookStep()] };
  }
  return {
    title: runbook.title,
    description: runbook.description ?? "",
    steps: runbook.steps.map((step) => ({
      title: step.title,
      instructions: step.instructions,
      command: step.command ?? "",
      expectedOutcome: step.expectedOutcome,
    })),
  };
}

/**
 * The request body of validated form values. An empty description is sent as
 * null, which clears it, and an empty command as null, since the server
 * refuses a blank one.
 */
export function runbookFormToRequest(values: RunbookFormValues): RunbookCreateRequest {
  return {
    title: values.title,
    description: values.description === "" ? null : values.description,
    steps: values.steps.map((step) => ({
      title: step.title,
      instructions: step.instructions,
      command: step.command === "" ? null : step.command,
      expectedOutcome: step.expectedOutcome,
    })),
  };
}

/** The name of the member who last changed the runbook, or null when it is not known. */
export function runbookEditorName(
  runbook: Pick<Runbook, "updatedByFirstName" | "updatedByLastName">
): string | null {
  const name = [runbook.updatedByFirstName, runbook.updatedByLastName]
    .filter((part): part is string => !!part && part.trim() !== "")
    .join(" ")
    .trim();
  return name === "" ? null : name;
}
