import type {
  Playbook,
  PlaybookCreateRequest,
  PlaybookFormInput,
  PlaybookFormValues,
} from "../schemas";

type PlaybookFormEntry = PlaybookFormInput["runbooks"][number];

/** An empty entry, as the editor adds it: no runbook chosen yet. */
export function emptyPlaybookEntry(): PlaybookFormEntry {
  return { runbookId: "", condition: "" };
}

/**
 * Form values of the create dialog, which starts with one empty entry since
 * a playbook needs at least one runbook, or of the edit dialog for `playbook`.
 */
export function playbookFormDefaults(playbook?: Playbook): PlaybookFormInput {
  if (!playbook) {
    return { title: "", description: "", runbooks: [emptyPlaybookEntry()] };
  }
  return {
    title: playbook.title,
    description: playbook.description ?? "",
    runbooks: playbook.runbooks.map((entry) => ({
      runbookId: entry.runbookId,
      condition: entry.condition,
    })),
  };
}

/**
 * The request body of validated form values, the entries in the order shown.
 * An empty description is sent as null, which clears it.
 */
export function playbookFormToRequest(values: PlaybookFormValues): PlaybookCreateRequest {
  return {
    title: values.title,
    description: values.description === "" ? null : values.description,
    runbooks: values.runbooks.map((entry) => ({
      runbookId: entry.runbookId,
      condition: entry.condition,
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
