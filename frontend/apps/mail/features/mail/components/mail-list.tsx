"use client";

import { useTranslations } from "next-intl";
import { TableLoading } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { ToggleGroup, ToggleGroupItem } from "@oba/ui/sky/toggle-group";
import { cn } from "@/lib/utils";
import { useMailParams } from "../hooks/use-mail-params";
import {
  MailFolder,
  MailFolderSchema,
  SharedMailboxSchema,
  type MailSummary,
  type MailView,
} from "../schemas";
import { MailLoadError, MailRefreshError } from "./mail-load-error";
import { MailRow } from "./mail-row";

export type MailListProps = {
  view: MailView;
  /** The mail the list shows; undefined while it loads or when it could not be loaded. */
  mails: MailSummary[] | undefined;
  /** Why the last request failed; null after one that did not. */
  error: Error | null;
  onRetry: () => void;
  selectedId: string | null;
  onSelect: (mailId: string) => void;
  className?: string;
};

/** Whether mail arrives here, so it can be unread and ask for an answer. */
export function isIncoming(view: MailView): boolean {
  return view === MailFolder.inbox || SharedMailboxSchema.safeParse(view).success;
}

/**
 * The mail of one folder with its search. Where mail arrives, the mail that
 * waits for an answer comes first and the list can be narrowed to unread
 * mail.
 */
export function MailList({
  view,
  mails,
  error,
  onRetry,
  selectedId,
  onSelect,
  className,
}: MailListProps) {
  const t = useTranslations("mail");
  const tMenu = useTranslations("menu");
  const [{ search, filter }, setParams] = useMailParams();
  const folder = MailFolderSchema.safeParse(view).data;
  const incoming = isIncoming(view);

  const sections = incoming
    ? [
        { label: t("needsAnswer"), rows: mails?.filter((mail) => mail.needsAnswer) ?? [] },
        { label: t("otherMail"), rows: mails?.filter((mail) => !mail.needsAnswer) ?? [] },
      ].filter((section) => section.rows.length > 0)
    : [{ label: null, rows: mails ?? [] }];

  const emptyText = search
    ? t("empty.search")
    : filter
      ? t("empty.unread")
      : t(`empty.${folder ?? "inbox"}`);

  return (
    <section
      aria-labelledby="mail-list-title"
      className={cn("bg-card flex min-h-0 flex-col overflow-hidden rounded-[20px]", className)}
    >
      <div className="flex h-16 shrink-0 items-center gap-2 pr-3 pl-5">
        <h1 id="mail-list-title" className="min-w-0 flex-1 truncate text-xl">
          {folder ? tMenu(`folders.${folder}`) : view}
        </h1>
        {incoming && (
          <ToggleGroup
            type="single"
            spacing={1}
            aria-label={t("filter.label")}
            value={filter ?? "all"}
            // Pressing the chosen item again reports "", which keeps the choice.
            onValueChange={(next) => {
              if (next) setParams({ filter: next === "unread" ? "unread" : null });
            }}
            className="bg-secondary rounded-[13px] p-[3px]"
          >
            {(["all", "unread"] as const).map((option) => (
              <ToggleGroupItem
                key={option}
                value={option}
                size="sm"
                className="text-muted-foreground data-[state=on]:bg-card data-[state=on]:text-foreground rounded-[10px] text-[13px]"
              >
                {t(`filter.${option}`)}
              </ToggleGroupItem>
            ))}
          </ToggleGroup>
        )}
      </div>
      <SearchInput
        value={search}
        onSearchChange={(next) => setParams({ search: next ?? null, mail: null })}
        label={t("search")}
        clearLabel={t("clearSearch")}
        className="mx-3 mb-2 w-auto shrink-0 sm:w-auto"
      />
      <div className="min-h-0 flex-1 overflow-auto px-2 pb-3">
        {error && mails && <MailRefreshError onRetry={onRetry} />}
        {error && !mails ? (
          <MailLoadError error={error} onRetry={onRetry} isSharedMailbox={!folder} />
        ) : !mails ? (
          <TableLoading label={t("loading")} />
        ) : mails.length === 0 ? (
          <p className="text-muted-foreground mx-8 my-16 text-center text-sm leading-relaxed">
            {emptyText}
          </p>
        ) : (
          sections.map(({ label, rows }) => (
            <div key={label ?? view} className="mt-3 first:mt-1">
              {label && (
                <h2 className="text-muted-foreground flex gap-2 px-3 pb-1.5 text-[13px] font-medium">
                  {label}
                  <span>{rows.length}</span>
                </h2>
              )}
              <ul>
                {rows.map((mail) => (
                  <li
                    key={mail.id}
                    className="after:bg-border after:mx-3 after:my-px after:block after:h-px last:after:hidden"
                  >
                    <MailRow mail={mail} isSelected={mail.id === selectedId} onSelect={onSelect} />
                  </li>
                ))}
              </ul>
            </div>
          ))
        )}
      </div>
    </section>
  );
}
