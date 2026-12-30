"use client";

import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";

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
import { Field, Input } from "@oba/ui/sky/field";
import { ListEmptyState } from "@oba/ui/sky/page-states";
import { useCurrentQuery } from "@/features/rules/components/file-detail";
import { ScopePage, type ReadyScope } from "@/features/scope/components";
import { ListToolbar, NewButton } from "@/features/scope/components/list-toolbar";
import { mountRefOf } from "@/features/scope/components/mount-paths";
import { editTarget } from "@/features/scope/components/scope-data";
import type { Owner } from "@/features/scope/schemas";
import { newSkillContent, skillNameIssue } from "@/features/versions/components/draft-rules";
import {
  useChangeWrite,
  useEditSource,
  type EditSource,
} from "@/features/versions/hooks/use-change-write";
import { useSaveDraftFile } from "@/features/versions/hooks/use-versions";
import { describeError } from "@/lib/api/error-text";

import { skillDetailHref } from "./skill-links";
import { filterSkillRows, type SkillRow } from "./skill-rows";
import { SkillsSource } from "./skills-source";
import { SkillsTable } from "./skills-table";

/**
 * Creates a skill's folder with a `SKILL.md` to fill in. A new skill is
 * followed by more edits of its files, so it goes into the member's open
 * change of the pack, which it starts when none is open.
 */
function NewSkillDialog({
  target,
  source,
  rows,
  onCreated,
}: {
  /** The pack the skill is added to. */
  target: Owner;
  source: EditSource;
  rows: readonly SkillRow[];
  onCreated: (directory: string) => void;
}) {
  const t = useTranslations("skills");
  const tRules = useTranslations("versions.rules");
  const tApi = useTranslations("apiErrors");
  const save = useSaveDraftFile();
  const writer = useChangeWrite(source);
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const taken = rows.map((row: SkillRow) => row.directory.split("/").pop() ?? row.directory);
  // A mounted pack's skills share the root's skills folder, so their names carry the pack's prefix.
  const mountedName = mountRefOf(target)?.name ?? null;
  const issue = name === "" ? null : skillNameIssue(tRules, name, taken, mountedName);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const refusal = skillNameIssue(tRules, name, taken, mountedName);
    if (refusal !== null) {
      setError(refusal);
      return;
    }
    const directory = `.agents/skills/${name.trim()}`;
    setError(null);
    try {
      const draftId =
        source.kind === "change" ? source.draft.id : await writer.startChange(target.id);
      await save.mutateAsync({
        draftId,
        data: {
          path: `${directory}/SKILL.md`,
          encoding: "UTF_8",
          content: newSkillContent(name),
        },
      });
      setOpen(false);
      setName("");
      onCreated(directory);
    } catch (failure: unknown) {
      setError(describeError(tApi, failure));
    }
  };

  if (source.kind === "locked") {
    return <NewButton label={t("list.newSkill")} lockedBy={source.openPackName} />;
  }

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <NewButton label={t("list.newSkill")} />
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={(event) => void submit(event)} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{t("list.newSkill")}</DialogTitle>
            <DialogDescription>
              {t.rich("newDialog.description", {
                pack: target.name,
                code: (chunks) => <code>{chunks}</code>,
              })}
            </DialogDescription>
          </DialogHeader>
          <Field
            label={t("newDialog.name")}
            hint={
              mountedName === null ? undefined : t("newDialog.mountedHint", { pack: mountedName })
            }
            error={issue ?? error}
          >
            <Input
              value={name}
              onChange={(event) => setName(event.target.value)}
              className="font-mono"
            />
          </Field>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => setOpen(false)}>
              {t("newDialog.cancel")}
            </Button>
            <Button
              type="submit"
              disabled={save.isPending || writer.isPending || issue !== null || name.trim() === ""}
            >
              {t("newDialog.create")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

/** The toolbar and the table; a row opens the skill's own page. */
function SkillsView({ rows, ready }: { rows: readonly SkillRow[]; ready: ReadyScope }) {
  const t = useTranslations("skills.list");
  const tList = useTranslations("listParts");
  const router = useRouter();
  const current = useCurrentQuery();
  const [search, setSearch] = useState("");
  const visible = filterSkillRows(rows, search);
  const source = useEditSource(ready);
  const target = editTarget(ready.scope, ready.owners);
  const create =
    target !== null && source !== null ? (
      <NewSkillDialog
        target={target}
        source={source}
        rows={rows}
        onCreated={(directory: string) => router.push(skillDetailHref(directory, current))}
      />
    ) : null;

  return (
    <div className="flex flex-col gap-4">
      <ListToolbar
        filter={ready.inheritedFilter}
        search={
          rows.length === 0
            ? undefined
            : {
                value: search,
                onChange: setSearch,
                label: t("searchLabel"),
                placeholder: t("searchPlaceholder"),
              }
        }
        create={create}
      />
      {visible.length === 0 ? (
        <ListEmptyState
          filtered={rows.length > 0}
          onClearFilters={() => setSearch("")}
          create={create}
          labels={{
            emptyTitle: t("emptyTitle"),
            emptyDescription: t("emptyDescription"),
            filteredTitle: t("filteredTitle"),
            filteredDescription: t("filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <SkillsTable
          rows={visible}
          hrefOf={(directory: string) => skillDetailHref(directory, current)}
          effective={ready.effective}
          owners={ready.owners}
          scope={ready.scope}
        />
      )}
    </div>
  );
}

/** Every skill the chosen repository or pack delivers, with its `SKILL.md` and supporting files. */
export function SkillsPage() {
  const t = useTranslations("skills");
  return (
    <ScopePage title={t("title")} description={t("description")}>
      {(ready: ReadyScope) => (
        <SkillsSource ready={ready}>
          {(rows: readonly SkillRow[]) => <SkillsView rows={rows} ready={ready} />}
        </SkillsSource>
      )}
    </ScopePage>
  );
}
