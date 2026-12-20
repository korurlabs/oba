"use client";

import { useTranslations } from "next-intl";
import { Plus } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useAppleConnections, useCreateAppleConnection } from "../hooks/use-apple-connections";
import { AppleBusinessStep } from "./apple-business-step";
import { AppleConnectionDelete } from "./apple-connection-delete";
import { AppleConnectionStatusSection } from "./apple-connection-status";
import { ApplePushStep } from "./apple-push-step";

interface AppleConnectionTabProps {
  organizationId: string;
}

/**
 * The organization's Apple connection, through which its Macs enroll: create
 * it, see its status and the expiry of every credential, link it to Apple
 * Business and Apple Push, renew both, and delete it. Shown only to an OWNER or ADMIN, the only roles the API lets read
 * the connection, so every control is usable.
 */
export function AppleConnectionTab({ organizationId }: AppleConnectionTabProps) {
  const t = useTranslations("integrations.apple");
  const { data: response, isLoading, isError, refetch } = useAppleConnections(organizationId);
  const create = useCreateAppleConnection(organizationId);
  // The API keeps at most one connection per organization.
  const connection = response?.data?.[0] ?? null;

  return (
    <section className="flex flex-col gap-6" aria-labelledby="organization-apple-title">
      <div className="flex min-h-9 flex-col gap-1">
        <h2 id="organization-apple-title" className="text-xl">
          {t("title")}
        </h2>
        <p className="text-muted-foreground text-sm">{t("description")}</p>
      </div>

      {isLoading ? (
        <TableLoading label={t("loading")} />
      ) : isError && !response ? (
        <OrganizationLoadError onRetry={() => void refetch()} />
      ) : connection ? (
        <>
          <AppleConnectionStatusSection connection={connection} />
          <AppleBusinessStep organizationId={organizationId} connection={connection} />
          <ApplePushStep organizationId={organizationId} connection={connection} />
          <AppleConnectionDelete organizationId={organizationId} connection={connection} />
        </>
      ) : (
        <EmptyState
          title={t("emptyTitle")}
          description={t("emptyDescription")}
          action={
            <Button size="sm" disabled={create.isPending} onClick={() => create.mutate()}>
              <Plus aria-hidden="true" />
              {create.isPending ? t("creating") : t("create")}
            </Button>
          }
        />
      )}
    </section>
  );
}
