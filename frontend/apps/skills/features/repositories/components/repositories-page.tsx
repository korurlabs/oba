"use client";

import { useState, type FormEvent } from "react";
import { Pencil } from "lucide-react";
import { useTranslations } from "next-intl";
import { parseAsStringEnum, useQueryState } from "nuqs";

import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { SearchInput } from "@oba/ui/sky/search-input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { RepositoryLink } from "@/components/common";
import { filterLabels } from "@/components/common/list-parts";
import { firstIssue } from "@/lib/forms";
import { describeError } from "@/lib/api/error-text";
import { useIdentity } from "@/lib/identity/identity-context";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@oba/ui/sky/dialog";
import { Field, Input, NativeSelect } from "@oba/ui/sky/field";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";

import { NewButton } from "@/features/scope/components/list-toolbar";

import { useAllRepositories, useUpdateRepository } from "../hooks/use-repositories";
import {
  createRepositoryUpdateRequestSchema,
  RepositoryStatusSchema,
  type RepositoryListResponse,
  type RepositoryStatus,
} from "../schemas";
import { ConnectRepositoryDialog } from "./connect-repository-dialog";
import { RepositoryPacksDialog } from "./repository-packs-dialog";

export function EditRepositoryDialog({ repository }: { repository: RepositoryListResponse }) {
  const t = useTranslations("repositories");
  const tRoot = useTranslations();
  const tForms = useTranslations("forms");
  const tApi = useTranslations("apiErrors");
  const update = useUpdateRepository();
  const [open, setOpen] = useState(false);
  const [name, setName] = useState(repository.name);
  const [template, setTemplate] = useState(repository.ticketUrlTemplate ?? "");
  const [status, setStatus] = useState(repository.status);
  const [error, setError] = useState<string | null>(null);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const parsed = createRepositoryUpdateRequestSchema(t).safeParse({
      name,
      ticketUrlTemplate: template,
      status,
    });
    if (!parsed.success) {
      setError(firstIssue(tForms, parsed.error));
      return;
    }
    setError(null);
    update.mutate(
      { id: repository.id, data: parsed.data },
      {
        onSuccess: () => setOpen(false),
        onError: (failure: unknown) => setError(describeError(tApi, failure)),
      }
    );
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next: boolean) => {
        setOpen(next);
        setError(null);
        if (next) {
          setName(repository.name);
          setTemplate(repository.ticketUrlTemplate ?? "");
          setStatus(repository.status);
        }
      }}
    >
      <DialogTrigger asChild>
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={t("edit.title", { name: repository.name })}
        >
          <Pencil aria-hidden />
        </Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={submit} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{t("edit.title", { name: repository.name })}</DialogTitle>
            <DialogDescription>{repository.remoteUrl}</DialogDescription>
          </DialogHeader>
          <Field label={t("fields.name")}>
            <Input value={name} maxLength={100} onChange={(event) => setName(event.target.value)} />
          </Field>
          <Field label={t("fields.ticketUrlTemplate")} hint={t("edit.templateHint")}>
            <Input
              value={template}
              maxLength={500}
              placeholder={t("edit.templatePlaceholder")}
              onChange={(event) => setTemplate(event.target.value)}
            />
          </Field>
          <Field label={t("fields.status")} hint={t("edit.statusHint")}>
            <NativeSelect
              value={status}
              onChange={(event) => setStatus(RepositoryStatusSchema.parse(event.target.value))}
            >
              <option value="ACTIVE">{t("statuses.ACTIVE")}</option>
              <option value="ARCHIVED">{t("statuses.ARCHIVED")}</option>
            </NativeSelect>
          </Field>
          {error !== null && (
            <p className="text-error text-sm" role="alert">
              {error}
            </p>
          )}
          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              onClick={() => setOpen(false)}
              disabled={update.isPending}
            >
              {t("edit.cancel")}
            </Button>
            <Button type="submit" disabled={update.isPending}>
              {tRoot("save")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

/**
 * The repositories the search finds by name or remote, ignoring case, with
 * the chosen status only; an empty search and no status keep every one. The
 * list holds every repository of the organization, so it is narrowed in the
 * browser.
 */
export function searchRepositories(
  repositories: readonly RepositoryListResponse[],
  search: string,
  status: RepositoryStatus | null
): RepositoryListResponse[] {
  const needle = search.trim().toLowerCase();
  return repositories.filter(
    (repository: RepositoryListResponse) =>
      (status === null || repository.status === status) &&
      (needle === "" ||
        repository.name.toLowerCase().includes(needle) ||
        repository.remoteUrl.toLowerCase().includes(needle))
  );
}

/**
 * Every repository Skills delivers to. An owner connects a repository here; one
 * is also connected when its first session is recorded. An admin renames,
 * links tickets or archives them, and an owner picks the packs each one uses.
 * The Status filter is bound to `?status`.
 */
export function RepositoriesPage() {
  const t = useTranslations("repositories");
  const tList = useTranslations("listParts");
  const tApi = useTranslations("apiErrors");
  const { can } = useIdentity();
  const [status, setStatus] = useQueryState(
    "status",
    parseAsStringEnum(RepositoryStatusSchema.options)
  );
  const [search, setSearch] = useState("");
  const [connectOpen, setConnectOpen] = useState(false);
  const [connectRun, setConnectRun] = useState(0);
  const repositories = useAllRepositories();
  const rows = searchRepositories(repositories.data?.data ?? [], search, status);
  const statusCategory: FilterCategory = {
    key: "status",
    label: t("fields.status"),
    mode: "single",
    options: RepositoryStatusSchema.options.map((value: RepositoryStatus) => ({
      value,
      label: t(`statuses.${value}`),
    })),
    value: status,
    onChange: (value: string | null) =>
      void setStatus(value === null ? null : RepositoryStatusSchema.parse(value)),
  };

  const connect = can("OWNER") ? (
    <NewButton
      label={t("page.connect")}
      onClick={() => {
        setConnectRun((run: number) => run + 1);
        setConnectOpen(true);
      }}
    />
  ) : null;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("page.title")} description={t("page.description")} />
      <ListToolbar
        search={
          <SearchInput
            value={search}
            onSearchChange={(next: string | undefined) => setSearch(next ?? "")}
            label={t("page.search")}
            placeholder={t("page.searchPlaceholder")}
            clearLabel={tList("clearSearch")}
          />
        }
        filters={
          <FilterPopover
            categories={[statusCategory]}
            onClear={() => void setStatus(null)}
            labels={filterLabels(tList)}
          />
        }
        create={connect}
      />
      {repositories.error !== null && repositories.data === undefined ? (
        <LoadError
          title={t("page.loadFailed")}
          message={describeError(tApi, repositories.error)}
          onRetry={() => void repositories.refetch()}
        />
      ) : repositories.data === undefined ? (
        <TableLoading label={t("page.loading")} />
      ) : rows.length === 0 ? (
        <ListEmptyState
          filtered={status !== null || search !== ""}
          onClearFilters={() => {
            setSearch("");
            void setStatus(null);
          }}
          create={connect}
          labels={{
            emptyTitle: t("page.emptyTitle"),
            emptyDescription: t("page.emptyDescription"),
            filteredTitle: t("page.filteredTitle"),
            filteredDescription: t("page.filteredDescription"),
            clearFilters: tList("clearFilters"),
          }}
        />
      ) : (
        <>
          {repositories.error !== null && (
            <p className="text-warning-text text-sm" role="status">
              {t("page.reloadFailed", { reason: describeError(tApi, repositories.error) })}
            </p>
          )}
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t("fields.name")}</TableHead>
                <TableHead>{t("fields.remote")}</TableHead>
                <TableHead>{t("fields.ticketUrlTemplate")}</TableHead>
                <TableHead>{t("fields.status")}</TableHead>
                <TableHead>
                  <span className="sr-only">{t("page.actions")}</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((repository: RepositoryListResponse) => (
                <TableRow key={repository.id}>
                  <TableCell className="font-medium">
                    <RepositoryLink repositoryId={repository.id} name={repository.name} />
                  </TableCell>
                  <TableCell className="font-mono text-xs">{repository.remoteUrl}</TableCell>
                  <TableCell className="font-mono text-xs break-all whitespace-normal">
                    {repository.ticketUrlTemplate ?? (
                      <span className="text-muted-foreground font-sans">
                        {t("page.noTemplate")}
                      </span>
                    )}
                  </TableCell>
                  <TableCell>
                    <Badge variant={repository.status === "ACTIVE" ? "success" : "muted"}>
                      {t(`statuses.${repository.status}`)}
                    </Badge>
                  </TableCell>
                  <TableCell className="text-right">
                    {can("ADMIN") && <EditRepositoryDialog repository={repository} />}
                    {can("OWNER") && (
                      <RepositoryPacksDialog
                        repositoryId={repository.id}
                        repositoryName={repository.name}
                      />
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </>
      )}
      {connect !== null && (
        <ConnectRepositoryDialog
          key={connectRun}
          open={connectOpen}
          onOpenChange={setConnectOpen}
        />
      )}
    </div>
  );
}
