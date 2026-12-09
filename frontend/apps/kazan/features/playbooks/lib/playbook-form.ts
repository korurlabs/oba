import type {
  Playbook,
  PlaybookCreateRequest,
  PlaybookFormInput,
  PlaybookFormValues,
} from "../schemas";

/**
 * Form values of the create dialog, with no runbook chosen yet, or of the
 * edit dialog for `playbook`, with its stored runbooks selected.
 */
export function playbookFormDefaults(playbook?: Playbook): PlaybookFormInput {
  if (!playbook) {
    return { title: "", description: "", runbookIds: [] };
  }
  return {
    title: playbook.title,
    description: playbook.description ?? "",
    runbookIds: playbook.runbooks.map((runbook) => runbook.runbookId),
  };
}

/**
 * The request body of validated form values. The runbooks are a set the
 * agent chooses from, so their order carries no meaning. An empty
 * description is sent as null, which clears it.
 */
export function playbookFormToRequest(values: PlaybookFormValues): PlaybookCreateRequest {
  return {
    title: values.title,
    description: values.description === "" ? null : values.description,
    runbookIds: [...values.runbookIds],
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
