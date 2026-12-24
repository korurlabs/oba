"use client";

import { useMemo, useState } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { ConfirmDialog } from "@oba/ui/sky/confirm-dialog";
import { TableLoading } from "@oba/ui/sky/page-states";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { TextField } from "@oba/shared/features/form";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import {
  isStaleCloudflareError,
  useCloudflareConnections,
  useCreateCloudflareConnection,
  useDeleteCloudflareConnection,
  useUpdateCloudflareConnection,
} from "../hooks/use-cloudflare-connections";
import {
  cloudflareConnectionFormSchema,
  type CloudflareConnection,
  type CloudflareConnectionFormValues,
} from "../schemas";

/**
 * The organization's Cloudflare connection: without one, the setup in
 * Cloudflare Zero Trust and the connect form; with one, its values, edit and
 * delete. Shown only to an OWNER or ADMIN, the only roles the API lets read it.
 */
export function CloudflareConnectionTab({ organizationId }: { organizationId: string }) {
  const t = useTranslations("integrations.cloudflare");
  const { data: response, isLoading, isError, refetch } = useCloudflareConnections(organizationId);
  const create = useCreateCloudflareConnection(organizationId);
  const connection = response?.data?.[0] ?? null;

  return (
    <section className="flex flex-col gap-6" aria-labelledby="organization-cloudflare-title">
      <div className="flex min-h-9 flex-col gap-1">
        <h2 id="organization-cloudflare-title" className="text-xl">
          {t("title")}
        </h2>
        <p className="text-muted-foreground text-sm">{t("description")}</p>
      </div>

      {isLoading ? (
        <TableLoading label={t("loading")} />
      ) : isError && !response ? (
        <OrganizationLoadError onRetry={() => void refetch()} />
      ) : connection ? (
        // Keyed by the connection: an organization switch closes an open edit, so
        // it never saves one organization's values onto another's connection.
        <ConnectionDetails
          key={connection.id}
          organizationId={organizationId}
          connection={connection}
        />
      ) : (
        <div className="flex flex-col gap-4">
          <ol className="flex list-decimal flex-col gap-2 pl-5 text-sm">
            {(["application", "policy", "values"] as const).map((step) => (
              <li key={step}>{t(`setup.${step}`)}</li>
            ))}
          </ol>
          <div className="border-t border-dashed pt-4">
            {/* Keyed by the organization: values typed for one are never connected for another. */}
            <ConnectionForm
              key={organizationId}
              connection={null}
              isPending={create.isPending}
              onSubmit={(values) => create.mutate(values)}
            />
          </div>
        </div>
      )}
    </section>
  );
}

/**
 * The edit sends the version it started from, so a change another admin saved
 * in between is never overwritten unseen. That version is kept when the edit
 * opens: a background reload during the edit must not move it forward.
 */
function ConnectionDetails({
  organizationId,
  connection,
}: {
  organizationId: string;
  connection: CloudflareConnection;
}) {
  const t = useTranslations("integrations.cloudflare");
  const { formatDateTime } = useDateFormat();
  const update = useUpdateCloudflareConnection(organizationId);
  const remove = useDeleteCloudflareConnection(organizationId);
  // The version the open edit started from; null while not editing.
  const [editVersion, setEditVersion] = useState<number | null>(null);

  if (editVersion !== null) {
    const save = (values: CloudflareConnectionFormValues) =>
      update.mutate(
        { connectionId: connection.id, data: { ...values, version: editVersion } },
        {
          onSuccess: () => setEditVersion(null),
          // The reloaded connection replaces the form: a new edit starts from its version.
          onError: (error) => {
            if (isStaleCloudflareError(error)) {
              setEditVersion(null);
            }
          },
        }
      );

    return (
      <ConnectionForm
        connection={connection}
        isPending={update.isPending}
        onSubmit={save}
        onCancel={() => setEditVersion(null)}
      />
    );
  }

  return (
    <div className="flex flex-col gap-3">
      <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-2 text-sm">
        <dt className="text-muted-foreground">{t("teamDomainLabel")}</dt>
        <dd className="font-mono break-all">{connection.teamDomain}</dd>
        <dt className="text-muted-foreground">{t("audTagLabel")}</dt>
        <dd className="font-mono break-all">{connection.audTag}</dd>
        <dt className="text-muted-foreground">{t("createdAt")}</dt>
        <dd className="font-mono">{formatDateTime(connection.createdAt)}</dd>
        <dt className="text-muted-foreground">{t("updatedAt")}</dt>
        <dd className="font-mono">{formatDateTime(connection.updatedAt)}</dd>
      </dl>
      <div className="flex gap-2 border-t border-dashed pt-3">
        <Button size="sm" variant="outline" onClick={() => setEditVersion(connection.version)}>
          <Pencil aria-hidden="true" />
          {t("edit")}
        </Button>
        <ConfirmDialog
          trigger={
            <Button size="sm" variant="destructive" disabled={remove.isPending}>
              <Trash2 aria-hidden="true" />
              {t("deleteConnection")}
            </Button>
          }
          title={t("deleteConfirmTitle")}
          description={t("deleteConfirmDescription")}
          confirmLabel={t("deleteConnection")}
          cancelLabel={t("cancel")}
          destructive
          // The dialog closes at once; the hook's toast tells how the delete went.
          onConfirm={async () => remove.mutate(connection.id)}
        />
      </div>
    </div>
  );
}

interface ConnectionFormProps {
  connection: CloudflareConnection | null;
  isPending: boolean;
  onSubmit: (values: CloudflareConnectionFormValues) => void;
  onCancel?: () => void;
}

/** The team domain and AUD tag; after a refusal, shown in a toast, the values stay. */
function ConnectionForm({ connection, isPending, onSubmit, onCancel }: ConnectionFormProps) {
  const t = useTranslations("integrations.cloudflare");
  const schema = useMemo(() => cloudflareConnectionFormSchema(t), [t]);
  const form = useForm<CloudflareConnectionFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { teamDomain: connection?.teamDomain ?? "", audTag: connection?.audTag ?? "" },
    mode: "onChange",
  });

  return (
    <FormProvider {...form}>
      <form onSubmit={form.handleSubmit(onSubmit)} className="flex flex-col gap-4">
        <TextField
          name="teamDomain"
          label={t("teamDomainLabel")}
          placeholder="example.cloudflareaccess.com"
          control={form.control}
          required
          disabled={isPending}
          className="font-mono"
        />
        <TextField
          name="audTag"
          label={t("audTagLabel")}
          control={form.control}
          required
          disabled={isPending}
          className="font-mono"
        />
        <div className="flex justify-end gap-2">
          {onCancel && (
            <Button type="button" size="sm" variant="ghost" disabled={isPending} onClick={onCancel}>
              {t("cancel")}
            </Button>
          )}
          <Button type="submit" size="sm" disabled={isPending || !form.formState.isValid}>
            {isPending ? t("saving") : connection ? t("save") : t("connect")}
          </Button>
        </div>
      </form>
    </FormProvider>
  );
}
