"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { SearchInput } from "@oba/ui/sky/search-input";
import { cn } from "@/lib/utils";
import { mailSearchPath, mailViewOf } from "@/lib/routes";
import { useMailParams } from "../hooks/use-mail-params";

/**
 * The search of the top bar. It searches the folder in view, and the inbox
 * from a page without a list. The open mail gives way to what was found; a mail
 * being written closes too, and its text comes back with "New mail".
 */
export function MailSearch({ pathname, className }: { pathname: string; className?: string }) {
  const t = useTranslations("mail");
  const router = useRouter();
  const [{ search }, setParams] = useMailParams();
  const isOnList = mailViewOf(pathname) !== null;
  // From a page without a list the URL has the search only once the inbox is open, so the
  // field holds what it sent until then; else letters typed in that time would be lost.
  const [pushed, setPushed] = useState<string>();
  if (pushed !== undefined && isOnList && search === pushed) setPushed(undefined);

  return (
    <SearchInput
      value={pushed ?? search}
      onSearchChange={(next) => {
        if (isOnList) {
          setPushed(undefined);
          void setParams({ search: next ?? null, mail: null, compose: null });
        } else if (next) {
          setPushed(next);
          router.push(mailSearchPath(next));
        }
      }}
      label={t("search")}
      placeholder={t("searchHint")}
      clearLabel={t("clearSearch")}
      className={cn(
        "[&_input]:bg-card [&_input]:placeholder:text-muted-foreground [&_input]:h-10 [&_input]:rounded-[13px] [&_input]:border-transparent [&_input]:pl-10 [&_input]:shadow-none [&>svg:first-child]:left-3.5",
        className
      )}
    />
  );
}
