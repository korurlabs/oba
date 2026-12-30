"use client";

import { useTranslations } from "next-intl";
import { useState, type FormEvent } from "react";

import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Field, Input } from "@oba/ui/sky/field";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import type { PackResponse } from "@/features/scope/schemas";
import { describeError, type ApiErrorTranslator } from "@/lib/api/error-text";
import { SkillsApiError } from "@/lib/api/errors";
import { firstIssue } from "@/lib/forms";

import { useCreateRepository } from "../hooks/use-repositories";
import { useOrganizationPacksForPicker } from "../hooks/use-repository-packs";
import { createRepositoryCreateRequestSchema, type RepositoryCreateResponse } from "../schemas";
import { PackRowsEditor } from "./pack-rows-editor";
import {
  checkRows,
  refusedRowKey,
  type PackRow,
  type RepositoriesTranslator,
} from "./repository-pack-rows";

/** The refusal when no pack the repository would compose has an approved version, so there is nothing to release. */
const NOTHING_APPROVED = "SKL_CFG_038";

/** A refusal to show, and the pack row it points at, if any. */
type Failure = { message: string; rowKey: string | null };

function refusalText(
  t: RepositoriesTranslator,
  tApi: ApiErrorTranslator,
  failure: unknown
): string {
  return failure instanceof SkillsApiError && failure.code === NOTHING_APPROVED
    ? t("connect.nothingApproved")
    : describeError(tApi, failure);
}

/** Lists the packs the organization marks required, which Skills adds to every repository, such as "korur". */
function RequiredPacksEveryRepositoryGets({ packs }: { packs: readonly PackResponse[] }) {
  const t = useTranslations("repositories.connect");
  const names = packs
    .filter((pack: PackResponse) => pack.required)
    .map((pack: PackResponse) => pack.name);
  if (names.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("noRequired")}</p>;
  }
  return (
    <p className="text-sm">
      {t.rich("required", {
        names: names.join(", "),
        mono: (chunks) => <span className="font-mono">{chunks}</span>,
      })}
    </p>
  );
}

/**
 * An owner connects a repository by its git remote and chooses its own
 * packs, each at the root or in a folder. Skills builds its first release from
 * the organization's required packs and the chosen ones in the same request,
 * and connects nothing when there is no approved version to release (409
 * SKL_CFG_038), the organization already has the remote (409 SKL_VAL_019)
 * or a chosen pack or folder is refused; the dialog shows the refusal and
 * marks the row it names. Connect waits for the pack list, so a connect
 * never leaves out packs the owner meant to choose. The open state belongs to the
 * page: the first connect replaces the empty state that holds one of the
 * triggers, and the dialog must outlive it to show the release it built.
 * The page gives it a new `key` each time it opens, so every connect starts
 * from an empty form.
 */
export function ConnectRepositoryDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const t = useTranslations("repositories");
  const tScope = useTranslations("scope");
  const tForms = useTranslations("forms");
  const tApi = useTranslations("apiErrors");
  const create = useCreateRepository();
  const packs = useOrganizationPacksForPicker(open);
  const [remoteUrl, setRemoteUrl] = useState("");
  const [name, setName] = useState("");
  const [rows, setRows] = useState<PackRow[]>([]);
  const [failure, setFailure] = useState<Failure | null>(null);
  const [connected, setConnected] = useState<RepositoryCreateResponse | null>(null);
  const packData = packs.data?.data ?? undefined;
  const packsFailed = packs.error !== null && packData === undefined;

  // An edited row may fix what was refused, so the old refusal goes away.
  const updatePackRowsAndClearRefusal = (next: PackRow[]) => {
    setRows(next);
    setFailure(null);
  };

  /**
   * Checks the pack rows, then asks Skills to connect the repository with the
   * chosen packs in the order the rows show. A row Skills refuses is marked.
   *
   * Example: rows korur at the root and backend-java in services/api are sent
   * as `packs: [{ packId: <korur id>, rootPath: null }, { packId: <backend-java id>, rootPath: "services/api" }]`,
   * in that order. With no rows, `packs` is left out.
   */
  const submit = (event: FormEvent) => {
    event.preventDefault();
    const checked = checkRows(t, tScope, rows);
    if (!checked.ok) {
      setFailure({ message: checked.message, rowKey: checked.rowKey });
      return;
    }
    const chosen = checked.data.packs;
    const parsed = createRepositoryCreateRequestSchema(t, tScope).safeParse({
      remoteUrl,
      name,
      packs: chosen.length > 0 ? chosen : undefined,
    });
    if (!parsed.success) {
      setFailure({ message: firstIssue(tForms, parsed.error), rowKey: null });
      return;
    }
    setFailure(null);
    create.mutate(parsed.data, {
      onSuccess: (response) => {
        const data = response.data;
        if (data === null || data === undefined) {
          setFailure({
            message: t("connect.noRelease"),
            rowKey: null,
          });
          return;
        }
        setConnected(data);
      },
      onError: (refusal: unknown) =>
        setFailure({
          message: refusalText(t, tApi, refusal),
          rowKey: refusedRowKey(refusal, rows),
        }),
    });
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        {connected !== null ? (
          <div className="flex flex-col gap-4">
            <DialogHeader>
              <DialogTitle>{t("connect.title")}</DialogTitle>
              <DialogDescription>{t("connect.description")}</DialogDescription>
            </DialogHeader>
            <div className="flex flex-col gap-2 text-sm" role="status">
              <p>
                {t("connect.connected", {
                  name: connected.repository.name,
                  number: connected.release.number,
                  files: connected.release.fileCount,
                })}
              </p>
              <p>
                {t.rich("connect.sync", {
                  remote: connected.repository.remoteUrl,
                  code: (chunks) => <code className="font-mono">{chunks}</code>,
                  mono: (chunks) => <span className="font-mono break-all">{chunks}</span>,
                })}
              </p>
            </div>
            <DialogFooter>
              <Button type="button" onClick={() => onOpenChange(false)}>
                {t("connect.close")}
              </Button>
            </DialogFooter>
          </div>
        ) : (
          <form onSubmit={submit} className="flex flex-col gap-4">
            <DialogHeader>
              <DialogTitle>{t("connect.title")}</DialogTitle>
              <DialogDescription>{t("connect.description")}</DialogDescription>
            </DialogHeader>
            <Field label={t("fields.remote")} hint={t("connect.remoteHint")}>
              <Input
                value={remoteUrl}
                maxLength={500}
                autoFocus
                placeholder={t("connect.remotePlaceholder")}
                className="font-mono"
                onChange={(event) => setRemoteUrl(event.target.value)}
              />
            </Field>
            <Field label={t("fields.name")} hint={t("connect.nameHint")}>
              <Input
                value={name}
                maxLength={100}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            <fieldset className="flex flex-col gap-3">
              <legend className="mb-2 text-sm font-medium">{t("connect.packs")}</legend>
              {packsFailed ? (
                <LoadError
                  title={t("packs.loadFailed")}
                  message={describeError(tApi, packs.error)}
                  onRetry={() => void packs.refetch()}
                />
              ) : packData === undefined ? (
                <TableLoading label={t("packs.loading")} />
              ) : (
                <>
                  <RequiredPacksEveryRepositoryGets packs={packData} />
                  <PackRowsEditor
                    packs={packData}
                    rows={rows}
                    invalidRowKey={failure?.rowKey ?? null}
                    disabled={create.isPending}
                    onChange={updatePackRowsAndClearRefusal}
                  />
                </>
              )}
            </fieldset>
            {failure !== null && (
              <p className="text-error text-sm" role="alert">
                {failure.message}
              </p>
            )}
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => onOpenChange(false)}
                disabled={create.isPending}
              >
                {t("connect.cancel")}
              </Button>
              <Button type="submit" disabled={create.isPending || packData === undefined}>
                {t("connect.submit")}
              </Button>
            </DialogFooter>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}
