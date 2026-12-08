import type {
  Playbook,
  PlaybookCreateRequest,
  PlaybookFormInput,
  PlaybookFormValues,
} from "../schemas";

type PlaybookFormStep = PlaybookFormInput["steps"][number];

/** An empty step, as the editor adds it. */
export function emptyPlaybookStep(): PlaybookFormStep {
  return { title: "", instructions: "", command: "", expectedOutcome: "" };
}

/**
 * Form values of the create dialog, which starts with one empty step since a
 * playbook needs at least one, or of the edit dialog for `playbook`.
 */
export function playbookFormDefaults(playbook?: Playbook): PlaybookFormInput {
  if (!playbook) {
    return { title: "", description: "", steps: [emptyPlaybookStep()] };
  }
  return {
    title: playbook.title,
    description: playbook.description ?? "",
    steps: playbook.steps.map((step) => ({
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
export function playbookFormToRequest(values: PlaybookFormValues): PlaybookCreateRequest {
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

/** The name of the member who last changed the playbook, or null when it is not known. */
export function playbookEditorName(
  playbook: Pick<Playbook, "updatedByFirstName" | "updatedByLastName">
): string | null {
  const name = [playbook.updatedByFirstName, playbook.updatedByLastName]
    .filter((part): part is string => !!part && part.trim() !== "")
    .join(" ")
    .trim();
  return name === "" ? null : name;
}
