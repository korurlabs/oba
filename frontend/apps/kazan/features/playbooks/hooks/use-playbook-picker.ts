"use client";

import { useMemo } from "react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import type { SelectOption } from "@oba/shared/features/form/components";
import { isPlaybooksClosed } from "../lib/playbook-access";
import { playbookOptions, type StoredPlaybook } from "../lib/playbook-options";
import { PlaybookSortBy, type PlaybookListParams } from "../schemas";
import { usePlaybooks } from "./use-playbooks";

/** Every playbook, by key: a picker searches them in the browser. */
export const PLAYBOOK_PICKER_PARAMS: PlaybookListParams = {
  sortBy: PlaybookSortBy.key,
  sortDirection: "asc",
};

interface PlaybookPickerOptions {
  /** False while the picker is not shown, so the list is not loaded for nothing. */
  shown: boolean;
  /** The playbook the record names now, kept in the options. */
  stored?: StoredPlaybook | null;
  /** The label of a stored playbook that was deleted since. */
  deletedLabel: string;
}

export interface PlaybookPicker {
  options: SelectOption[];
  isLoading: boolean;
  /** The list failed to load; the picker shows only the stored playbook. */
  isError: boolean;
}

/**
 * The options of a playbook picker. A guest of the organization, whom the API
 * refuses the playbooks, gets no list; the stored playbook still shows.
 */
export function usePlaybookPicker({
  shown,
  stored,
  deletedLabel,
}: PlaybookPickerOptions): PlaybookPicker {
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const open = !isPlaybooksClosed(me, me?.defaultOrganizationId);
  const query = usePlaybooks(PLAYBOOK_PICKER_PARAMS, { enabled: open && shown });

  const options = useMemo(
    () => playbookOptions(query.data?.data ?? [], stored, deletedLabel),
    [query.data, stored, deletedLabel]
  );

  return {
    options,
    isLoading: open && shown && query.isPending,
    isError: shown && query.isError,
  };
}
