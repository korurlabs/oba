"use client";

import { useEffect, useMemo, useState } from "react";
import { FormProvider, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { AlertCircle, ExternalLink, Info } from "lucide-react";
import { ULAK_LINKS } from "@oba/shared/constants/apps";
import { SelectField, TextField, type SelectOption } from "@oba/shared/features/form";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { FormControl, FormField, FormItem, FormLabel } from "@/components/ui/form";
import { Label } from "@/components/ui/label";
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group";
import { InlineAlert } from "@/components/ui/inline-alert";
import { Skeleton } from "@/components/ui/skeleton";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import {
  useAzureConnections,
  useCreateBackupSource,
  useCreateBackupVault,
} from "../hooks/use-backups";
import { backupErrorKey } from "../lib/backup-errors";
import {
  BACKUP_SOURCE_NAME_MAX_LENGTH,
  BackupSourceTarget,
  BackupSourceTargetSchema,
  createBackupSourceFormSchema,
  subscriptionIdOf,
  type AzureConnection,
  type BackupSourceFormInput,
  type BackupSourceFormValues,
} from "../schemas";

interface BackupSourceDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

const EMPTY_FORM: BackupSourceFormInput = {
  target: BackupSourceTarget.POSTGRES,
  connectionId: "",
  resourceId: "",
  name: "",
};

/** What each choice follows, in the order the dialog offers them. */
const TARGETS = BackupSourceTargetSchema.options;

/** The shape of each resource id, shown as the placeholder of its field. */
const RESOURCE_ID_PLACEHOLDER: Record<BackupSourceTarget, string> = {
  [BackupSourceTarget.POSTGRES]:
    "/subscriptions/…/resourceGroups/…/providers/Microsoft.DBforPostgreSQL/flexibleServers/…",
  [BackupSourceTarget.VAULT]:
    "/subscriptions/…/resourceGroups/…/providers/Microsoft.DataProtection/backupVaults/…",
};

/** The CONNECTED connections, the only ones that can hold a source. */
export function connectedAzureConnections(
  connections: readonly AzureConnection[] | undefined
): AzureConnection[] {
  return (connections ?? []).filter((connection) => connection.status === "CONNECTED");
}

/**
 * Warns, without blocking, when the pasted resource id names a subscription
 * the chosen connection did not list at its last check. The list may be
 * stale, so the server decides.
 */
function SubscriptionHint({ connections }: { connections: AzureConnection[] }) {
  const t = useTranslations("backupRuns");
  const connectionId = useWatch<BackupSourceFormInput, "connectionId">({ name: "connectionId" });
  const resourceId = useWatch<BackupSourceFormInput, "resourceId">({ name: "resourceId" });
  const connection = connections.find((candidate) => candidate.id === connectionId);
  const subscriptionId = subscriptionIdOf(resourceId ?? "");
  if (!connection || !subscriptionId) return null;
  const listed = connection.subscriptions.some(
    (subscription) => subscription.subscriptionId.toLowerCase() === subscriptionId
  );
  if (listed) return null;
  return (
    <InlineAlert
      variant="warning"
      icon={<Info />}
      description={t("add.subscriptionNotListed", { connection: connection.name })}
    />
  );
}

/**
 * Adds backup sources, in one of two ways: an Azure PostgreSQL flexible
 * server, with an optional display name, or an Azure Backup vault, whose
 * every protected storage account becomes a source named after the account.
 * Both need a CONNECTED Azure connection and the resource id, whose expected
 * shape follows the choice. Without a CONNECTED connection it points to Ulak's Azure page instead of
 * the form. A refusal shows in the dialog, in the app's words where it is a
 * known one, and the entered values stay.
 */
export function BackupSourceDialog({ open, onOpenChange }: BackupSourceDialogProps) {
  const t = useTranslations("backupRuns");
  const tCommon = useTranslations("common");
  const tErrors = useTranslations("errors");
  const schema = useMemo(() => createBackupSourceFormSchema(t), [t]);
  const createSource = useCreateBackupSource();
  const createVault = useCreateBackupVault();
  const isPending = createSource.isPending || createVault.isPending;
  const connectionsQuery = useAzureConnections(open);
  const connections = useMemo(
    () => connectedAzureConnections(connectionsQuery.data?.data),
    [connectionsQuery.data?.data]
  );
  const [serverError, setServerError] = useState<string | null>(null);

  const connectionOptions = useMemo(
    (): SelectOption[] =>
      connections.map((connection) => ({ value: connection.id, label: connection.name })),
    [connections]
  );

  const form = useForm<BackupSourceFormInput, unknown, BackupSourceFormValues>({
    resolver: zodResolver(schema),
    defaultValues: EMPTY_FORM,
    mode: "onChange",
  });
  const target = useWatch({ control: form.control, name: "target" });
  const isVault = target === BackupSourceTarget.VAULT;

  // The dialog stays mounted between uses, so each opening starts empty, with
  // the only connection chosen when there is just one.
  const onlyConnectionId = connections.length === 1 ? connections[0]?.id : undefined;
  useEffect(() => {
    if (!open) return;
    setServerError(null);
    form.reset({ ...EMPTY_FORM, connectionId: onlyConnectionId ?? "" });
  }, [open, onlyConnectionId, form]);

  const onSubmit = (values: BackupSourceFormValues) => {
    setServerError(null);
    const callbacks = {
      onSuccess: () => onOpenChange(false),
      onError: (error: Error) => {
        const key = backupErrorKey(error);
        setServerError(key ? t(`errors.${key}`) : error.message || t("toast.saveError"));
      },
    };
    if (values.target === BackupSourceTarget.VAULT) {
      createVault.mutate(
        { connectionId: values.connectionId, resourceId: values.resourceId },
        callbacks
      );
      return;
    }
    createSource.mutate(
      {
        connectionId: values.connectionId,
        resourceId: values.resourceId,
        ...(values.name ? { name: values.name } : {}),
      },
      callbacks
    );
  };

  const handleTargetChange = (value: string, onChange: (value: BackupSourceTarget) => void) => {
    const parsed = BackupSourceTargetSchema.safeParse(value);
    if (!parsed.success) return;
    onChange(parsed.data);
    setServerError(null);
    // A vault names each source after its storage account, so a typed name would only be hidden.
    if (parsed.data === BackupSourceTarget.VAULT) {
      form.setValue("name", "", { shouldValidate: true });
    }
    // The id already typed is now checked against the shape of the new choice.
    if (form.getValues("resourceId")) void form.trigger("resourceId");
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  const renderBody = () => {
    if (connectionsQuery.isPending) {
      return (
        <div className="space-y-3 py-2" aria-busy="true">
          <Skeleton className="h-9 w-full" />
          <Skeleton className="h-9 w-full" />
        </div>
      );
    }
    if (connectionsQuery.isError) {
      return (
        <ComplianceLoadError
          message={tErrors("somethingWentWrong")}
          isRetrying={connectionsQuery.isFetching}
          onRetry={() => void connectionsQuery.refetch()}
        />
      );
    }
    if (connections.length === 0) {
      return (
        <div className="space-y-4 py-2">
          <p className="text-muted-foreground text-sm">{t("add.noConnection")}</p>
          <Button asChild variant="outline" size="sm" className="gap-2">
            <a href={ULAK_LINKS.azureIntegrations}>
              <ExternalLink className="h-4 w-4" />
              {t("add.openAzureConnections")}
            </a>
          </Button>
        </div>
      );
    }
    return (
      <FormProvider {...form}>
        <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
          <FormField
            control={form.control}
            name="target"
            render={({ field }) => (
              <FormItem>
                <FormLabel>{t("add.target")}</FormLabel>
                <FormControl>
                  <RadioGroup
                    value={field.value}
                    onValueChange={(value) => handleTargetChange(value, field.onChange)}
                    disabled={isPending}
                    className="gap-3"
                  >
                    {TARGETS.map((option) => (
                      <div key={option} className="flex items-start gap-2">
                        <RadioGroupItem
                          value={option}
                          id={`backup-target-${option}`}
                          className="mt-0.5"
                        />
                        <div className="flex flex-col gap-0.5">
                          <Label htmlFor={`backup-target-${option}`}>
                            {t(`add.targets.${option}`)}
                          </Label>
                          <span className="text-muted-foreground text-xs">
                            {t(`add.targetHints.${option}`)}
                          </span>
                        </div>
                      </div>
                    ))}
                  </RadioGroup>
                </FormControl>
              </FormItem>
            )}
          />
          <SelectField
            name="connectionId"
            label={t("add.connection")}
            control={form.control}
            required
            options={connectionOptions}
            disabled={isPending}
          />
          <TextField
            name="resourceId"
            label={t("add.resourceId")}
            description={isVault ? t("add.vaultResourceIdHint") : t("add.resourceIdHint")}
            control={form.control}
            required
            autoComplete="off"
            spellCheck={false}
            placeholder={RESOURCE_ID_PLACEHOLDER[target]}
            disabled={isPending}
          />
          <SubscriptionHint connections={connections} />
          {!isVault && (
            <TextField
              name="name"
              label={t("add.name")}
              description={t("add.nameHint")}
              control={form.control}
              autoComplete="off"
              maxLength={BACKUP_SOURCE_NAME_MAX_LENGTH}
              disabled={isPending}
            />
          )}
          {serverError && (
            <InlineAlert variant="danger" icon={<AlertCircle />} description={serverError} />
          )}
          <DialogFooter>
            <Button
              type="button"
              variant="ghost"
              onClick={() => handleOpenChange(false)}
              disabled={isPending}
            >
              {tCommon("cancel")}
            </Button>
            <Button type="submit" disabled={isPending || !form.formState.isValid}>
              {isPending ? t("add.submitting") : t(isVault ? "add.submitVault" : "add.submit")}
            </Button>
          </DialogFooter>
        </form>
      </FormProvider>
    );
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[640px]">
        <DialogHeader>
          <DialogTitle>{t("add.title")}</DialogTitle>
          <DialogDescription>{t("add.description")}</DialogDescription>
        </DialogHeader>
        {renderBody()}
      </DialogContent>
    </Dialog>
  );
}
