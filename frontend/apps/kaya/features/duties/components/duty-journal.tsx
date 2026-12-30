"use client";

import { useId, useRef } from "react";
import { useTranslations } from "next-intl";
import { parseAsInteger, useQueryState } from "nuqs";

import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { ListPagination } from "@/components/common/list-parts";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";

import { useDutyJournal } from "../hooks/use-duties";
import type { DutyJournalEntryListResponse } from "../schemas";
import { ReloadWarning, useDutyErrorText } from "./duty-parts";

const JOURNAL_PAGE_SIZE = 25;
/** The last page the server accepts; it refuses a later one instead of answering it empty. */
const JOURNAL_PAGE_MAX = 10_000;

const TEXT_FIELDS = ["observation", "action", "reason"] as const;

/**
 * What one run saw, did and why. An agent wrote the texts and may repeat what a
 * stranger wrote, so they render as plain text with hidden characters as
 * markers, never as Markdown, HTML or links.
 */
function JournalEntry({ entry }: { entry: DutyJournalEntryListResponse }) {
  const t = useTranslations("duties.journal");
  const { formatDateTime } = useDateFormat();
  const timeId = useId();
  return (
    <li className="flex flex-col gap-2 rounded-md border p-3">
      <time id={timeId} dateTime={entry.createdAt} className="text-muted-foreground text-xs">
        {formatDateTime(entry.createdAt)}
      </time>
      <dl className="flex flex-col gap-2" aria-labelledby={timeId}>
        {TEXT_FIELDS.map((field) => (
          <div key={field} className="flex flex-col gap-0.5">
            <dt className="text-muted-foreground text-xs">{t(`fields.${field}`)}</dt>
            <dd className="text-sm break-words whitespace-pre-wrap">
              {showHiddenCharacters(entry[field])}
            </dd>
          </div>
        ))}
      </dl>
    </li>
  );
}

/** What the runs of one duty wrote down, newest first, so a person can check the work of its agent. */
export function DutyJournal({ dutyId }: { dutyId: string }) {
  const t = useTranslations("duties.journal");
  const tGate = useTranslations("identityGate");
  const errorText = useDutyErrorText();
  const heading = useRef<HTMLHeadingElement>(null);
  const [urlPage, setPage] = useQueryState("journalPage", parseAsInteger.withDefault(1));
  // The server refuses a page outside these limits, which a hand-written address can hold.
  const page = Math.min(JOURNAL_PAGE_MAX, Math.max(1, urlPage));
  const { data, error, refetch } = useDutyJournal(dutyId, { page, amount: JOURNAL_PAGE_SIZE });
  const entries = data?.data ?? [];
  // The page of the answer, not of the URL: while a new page loads, the previous answer
  // stays on screen, and an empty later page does not mean that the journal is empty.
  const pastEnd = (data?.pagination?.currentPage ?? page) > 1;

  const goToPage = (next: number) => {
    void setPage(next);
    // The pressed button can be disabled or gone once the page is there, and long
    // entries would otherwise leave the person at the end of the new page.
    heading.current?.focus();
  };

  const retry = () => {
    void refetch();
    // The button gives way to the loading state, which would drop a keyboard user's place.
    heading.current?.focus();
  };

  return (
    <section className="flex flex-col gap-3" aria-labelledby="duty-journal-title">
      {/* The page scrolls below the app's header; the margin keeps the focus ring off that edge. */}
      <h2 id="duty-journal-title" ref={heading} tabIndex={-1} className="scroll-mt-4">
        {t("title")}
      </h2>
      {error && data && <ReloadWarning error={error} />}
      {error && !data ? (
        <LoadError
          title={t("loadError")}
          message={errorText(error)}
          onRetry={retry}
          retryLabel={tGate("tryAgain")}
        />
      ) : !data ? (
        <TableLoading label={t("loading")} />
      ) : entries.length > 0 ? (
        <>
          <ol className="flex flex-col gap-3" aria-labelledby="duty-journal-title">
            {entries.map((entry) => (
              <JournalEntry key={entry.id} entry={entry} />
            ))}
          </ol>
          <ListPagination
            pagination={data.pagination}
            noun={t("pageNoun")}
            onPageChange={goToPage}
          />
        </>
      ) : pastEnd ? (
        <EmptyState
          title={t("emptyPageTitle")}
          description={t("emptyPageDescription")}
          action={
            <Button variant="outline" onClick={() => goToPage(1)}>
              {t("firstPage")}
            </Button>
          }
        />
      ) : (
        <EmptyState title={t("emptyTitle")} description={t("emptyDescription")} />
      )}
    </section>
  );
}
