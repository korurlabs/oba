"use client";

import { useTranslations } from "next-intl";
import { useSession } from "next-auth/react";
import { Building } from "lucide-react";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { Button } from "@oba/ui/sky/button";

/**
 * Renders the page only for a member of an organization. A mailbox belongs to
 * an organization, so without one every list would stay empty without a
 * reason; the gate says why and where to create or join one.
 */
export function OrganizationGate({ children }: { children: React.ReactNode }) {
  const t = useTranslations("organizationGate");
  const { data: session, status } = useSession();

  if (status !== "authenticated" || session?.user?.defaultOrganizationId) return <>{children}</>;

  return (
    <div className="flex min-h-full flex-1 items-center justify-center p-4 py-16">
      <div className="w-full max-w-md space-y-6 text-center">
        <div className="flex justify-center">
          <div className="bg-primary/10 rounded-full p-4">
            <Building className="text-primary h-12 w-12" aria-hidden="true" />
          </div>
        </div>
        <div className="space-y-2">
          <h1 className="text-foreground text-2xl tracking-tight">{t("title")}</h1>
          <p className="text-muted-foreground text-sm">{t("description")}</p>
        </div>
        <Button asChild>
          <a href={ACCOUNT_LINKS.profile}>{t("action")}</a>
        </Button>
      </div>
    </div>
  );
}
