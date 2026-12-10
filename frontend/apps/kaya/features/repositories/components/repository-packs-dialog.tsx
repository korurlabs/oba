"use client";

import { useState, type FormEvent } from "react";
import { Layers } from "lucide-react";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@oba/ui/sky/dialog";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import type { PackResponse, RepositoryPackEntryResponse } from "@/features/scope/schemas";
import { describeError } from "@/lib/api/error-text";

import { useRepositoryPackChoice, useUpdateRepositoryPacks } from "../hooks/use-repository-packs";
import { PackRowsEditor } from "./pack-rows-editor";
import {
  checkRows,
  refusedRowKey,
  requiredEntries,
  rowsOf,
  rowsWith,
  type PackRow,
} from "./repository-pack-rows";

/** A refusal to show, and the row it points at, if any. */
type Failure = { message: string; rowKey: string | null };

function RequiredRows({ entries }: { entries: readonly RepositoryPackEntryResponse[] }) {
  const t = useTranslations("repositories.packs");
  if (entries.length === 0) return null;
  return (
    <ul className="flex flex-col gap-1" aria-label={t("required")}>
      {entries.map((entry: RepositoryPackEntryResponse) => (
        <li key={entry.id} className="flex items-center gap-2 text-sm">
          <span className="font-mono">{entry.name}</span>
          <Badge variant="muted">{t("everyRepository")}</Badge>
        </li>
      ))}
    </ul>
  );
}

function PacksForm({
  repositoryId,
  packs,
  entries,
  addPackId,
  onSaved,
  onCancel,
}: {
  repositoryId: string;
  packs: readonly PackResponse[];
  entries: readonly RepositoryPackEntryResponse[];
  addPackId: string | undefined;
  onSaved: () => void;
  onCancel: () => void;
}) {
  const t = useTranslations("repositories");
  const tScope = useTranslations("scope");
  const tRoot = useTranslations();
  const tApi = useTranslations("apiErrors");
  const update = useUpdateRepositoryPacks();
  const [rows, setRows] = useState<PackRow[]>(() =>
    addPackId === undefined ? rowsOf(entries) : rowsWith(entries, addPackId)
  );
  const [failure, setFailure] = useState<Failure | null>(null);
  const required = requiredEntries(entries);
  const busy = update.isPending;

  const change = (next: PackRow[]) => {
    setRows(next);
    setFailure(null);
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const checked = checkRows(t, tScope, rows);
    if (!checked.ok) {
      setFailure({ message: checked.message, rowKey: checked.rowKey });
      return;
    }
    setFailure(null);
    update.mutate(
      { repositoryId, data: checked.data },
      {
        onSuccess: onSaved,
        onError: (error: unknown) =>
          setFailure({ message: describeError(tApi, error), rowKey: refusedRowKey(error, rows) }),
      }
    );
  };

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <RequiredRows entries={required} />
      <PackRowsEditor
        packs={packs}
        rows={rows}
        invalidRowKey={failure?.rowKey ?? null}
        disabled={busy}
        onChange={change}
      />
      {failure !== null && (
        <p className="text-error text-sm" role="alert">
          {failure.message}
        </p>
      )}
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onCancel} disabled={busy}>
          {t("packs.cancel")}
        </Button>
        <Button type="submit" disabled={busy}>
          {tRoot("save")}
        </Button>
      </DialogFooter>
    </form>
  );
}

/**
 * An owner picks the packs a repository uses, each at the repository root
 * or mounted in a folder. This dialog is the one place a repository's pack
 * list is written, from the Repositories page and from a pack's
 * repositories. Required packs come first and stay read only, since every
 * repository composes them. Saving publishes a new release; a refusal (an
 * invalid or overlapping folder, a mounted pack that another used pack
 * inherits, a rule not scoped to its folder) is shown in the dialog, with
 * the row it names marked.
 *
 * Without `open` the dialog brings its own icon button. With `open` the
 * caller opens it, as a pack's repository rows do, and no button is drawn.
 */
export function RepositoryPacksDialog({
  repositoryId,
  repositoryName,
  addPackId,
  open: openProp,
  onOpenChange,
}: {
  repositoryId: string;
  repositoryName: string;
  /** A pack to add: the form opens with it as a new row at the repository root, unless the list holds it. */
  addPackId?: string;
  open?: boolean;
  onOpenChange?: (open: boolean) => void;
}) {
  const t = useTranslations("repositories.packs");
  const tApi = useTranslations("apiErrors");
  const [ownOpen, setOwnOpen] = useState(false);
  const controlled = openProp !== undefined;
  const open = controlled ? openProp : ownOpen;
  const setOpen = (next: boolean) => {
    if (!controlled) setOwnOpen(next);
    onOpenChange?.(next);
  };
  const { packs, list } = useRepositoryPackChoice(repositoryId, open);
  const packData = packs.data?.data ?? undefined;
  const listData = list.data?.data ?? undefined;
  const failed = [packs, list].find((query) => query.error !== null && query.data === undefined);

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      {!controlled && (
        <DialogTrigger asChild>
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={t("title", { name: repositoryName })}
            title={t("button")}
          >
            <Layers aria-hidden />
          </Button>
        </DialogTrigger>
      )}
      <DialogContent className="sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>{t("title", { name: repositoryName })}</DialogTitle>
          <DialogDescription>{t("description")}</DialogDescription>
        </DialogHeader>
        {failed ? (
          <LoadError
            title={t("loadFailed")}
            message={describeError(tApi, failed.error)}
            onRetry={() => void failed.refetch()}
          />
        ) : packData === undefined || listData === undefined ? (
          <TableLoading label={t("loading")} />
        ) : (
          <PacksForm
            key={`${repositoryId}-${list.dataUpdatedAt}`}
            repositoryId={repositoryId}
            packs={packData}
            entries={listData.packs}
            addPackId={addPackId}
            onSaved={() => setOpen(false)}
            onCancel={() => setOpen(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}
