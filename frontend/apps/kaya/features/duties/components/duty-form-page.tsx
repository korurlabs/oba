"use client";

import { useTranslations } from "next-intl";

import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { useIdentity } from "@/lib/identity/identity-context";

import { useDuty } from "../hooks/use-duties";
import { DutyForm } from "./duty-form";
import { DutyLoadError, ReloadWarning } from "./duty-parts";

/** Loads the duty to change. Once it is there, a failed reload keeps the form and its typed text. */
function EditDuty({ dutyId }: { dutyId: string }) {
  const t = useTranslations("duties");
  const { organization } = useIdentity();
  const { data, error, refetch } = useDuty(dutyId);
  const duty = data?.data;
  if (!duty) {
    return error ? (
      <DutyLoadError error={error} onRetry={() => void refetch()} />
    ) : (
      <TableLoading label={t("loading")} />
    );
  }
  return (
    <>
      {error && <ReloadWarning error={error} />}
      <DutyForm key={`${organization.organizationId}/${dutyId}`} duty={duty} reload={refetch} />
    </>
  );
}

/** The page that creates a duty, or changes the one it is given; only for an admin or owner. */
export function DutyFormPage({ dutyId }: { dutyId?: string }) {
  const t = useTranslations("duties");
  const tTitles = useTranslations("pages.titles");
  const { organization, can } = useIdentity();
  // Above every component that loads: the list of repositories does not check the role itself.
  if (!can("ADMIN")) {
    return <EmptyState title={t("cannotShow")} description={t("errors.ORG_SEC_003")} />;
  }
  const isNew = dutyId === undefined;
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={tTitles(isNew ? "newDuty" : "editDuty")}
        back={
          isNew
            ? { href: "/duties", label: t("all") }
            : { href: `/duties/${encodeURIComponent(dutyId)}`, label: t("form.back") }
        }
      />
      {/* The key starts the form anew in another organization, whose lists hold other choices. */}
      {isNew ? <DutyForm key={organization.organizationId} /> : <EditDuty dutyId={dutyId} />}
    </div>
  );
}
