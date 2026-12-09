import type { SelectOption } from "@oba/shared/features/form/components";
import type { PlaybookListItem } from "../schemas";

/** A playbook a record already names, with its key and title null once it was deleted. */
export interface StoredPlaybook {
  playbookId?: string | null;
  playbookKey?: string | null;
  playbookTitle?: string | null;
}

/** "KPBK-02 · Ransomware response", or what is known of it. */
export function playbookLabel(playbook: { key?: string | null; title?: string | null }): string {
  return [playbook.key, playbook.title].filter(Boolean).join(" · ");
}

/**
 * The options of a playbook picker: the record's stored playbook first, so it
 * stays shown and selectable when it was deleted since or the list has not
 * loaded, then every live playbook by key.
 */
export function playbookOptions(
  playbooks: readonly Pick<PlaybookListItem, "id" | "key" | "title">[],
  stored: StoredPlaybook | null | undefined,
  deletedLabel: string
): SelectOption[] {
  const byId = new Map<string, SelectOption>();
  if (stored?.playbookId) {
    byId.set(stored.playbookId, {
      value: stored.playbookId,
      label:
        playbookLabel({ key: stored.playbookKey, title: stored.playbookTitle }) || deletedLabel,
    });
  }
  for (const playbook of playbooks) {
    byId.set(playbook.id, { value: playbook.id, label: playbookLabel(playbook) });
  }
  return [...byId.values()];
}
