"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useId, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft } from "lucide-react";
import { MarkdownEditor } from "@oba/shared/components/markdown-editor-lazy";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { EmptyState } from "@oba/ui/sky/page-states";
import { Skeleton } from "@/components/ui/skeleton";
import { ComplianceLoadError } from "../compliance-load-error";
import { RegisterLoadError } from "../register-load-error";

/** The register an item page belongs to: where its back link goes and what it says. */
export interface DetailRegister {
  href: string;
  label: string;
}

/** The register's back link over every state of an item page. */
function BackLink({ register }: { register: DetailRegister }) {
  return (
    <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
      <Link href={register.href}>
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        {register.label}
      </Link>
    </Button>
  );
}

/** The page frame every state shares, full width up to the sidebar like the registers. */
function DetailFrame({ register, children }: { register: DetailRegister; children: ReactNode }) {
  return (
    <div className="flex w-full flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <BackLink register={register} />
      {children}
    </div>
  );
}

interface ComplianceDetailLayoutProps {
  register: DetailRegister;
  /** The item's key, such as KRSK-07; a find without a key has none. */
  itemKey: string | null;
  title: string;
  subtitle?: ReactNode;
  /** Buttons at the header's trailing edge, such as Edit. */
  actions?: ReactNode;
  /** The item's fields, in the column on the right. */
  properties: ReactNode;
  /** The long texts and the linked items, in the main column. */
  children: ReactNode;
}

/**
 * The page of one compliance item, laid out like a ticket's page: the key
 * and title over a main column with the long texts and the linked items,
 * and the item's fields in a properties column on the right. Below the wide
 * breakpoint the properties come first, so the fields are read before the
 * texts.
 */
export function ComplianceDetailLayout({
  register,
  itemKey,
  title,
  subtitle,
  actions,
  properties,
  children,
}: ComplianceDetailLayoutProps) {
  const t = useTranslations("compliance.detail");
  return (
    <DetailFrame register={register}>
      <header className="border-primary/25 flex flex-wrap items-end justify-between gap-3 border-b border-dashed pb-4">
        <div className="flex min-w-0 flex-[1_1_20rem] flex-col gap-1">
          <h1 className="text-foreground flex min-w-0 flex-wrap items-center gap-x-2.5 gap-y-1 text-2xl font-semibold">
            {itemKey && (
              <Badge variant="outline" className="shrink-0 font-mono">
                {itemKey}
              </Badge>
            )}
            <span className="min-w-0 break-words">{title}</span>
          </h1>
          {subtitle && <div className="text-muted-foreground text-sm">{subtitle}</div>}
        </div>
        {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
      </header>

      <div className="grid w-full grid-cols-1 gap-x-6 gap-y-8 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <aside
          aria-label={t("properties")}
          className="lg:border-border flex min-w-0 flex-col gap-3 lg:col-start-2 lg:row-start-1 lg:border-l lg:pl-6"
        >
          <h2 className="text-foreground border-border border-b pb-1 text-xs font-semibold">
            {t("properties")}
          </h2>
          <dl className="flex flex-col gap-2">{properties}</dl>
        </aside>
        <div className="flex min-w-0 flex-col gap-8 lg:col-start-1 lg:row-start-1">{children}</div>
      </div>
    </DetailFrame>
  );
}

interface DetailSectionProps {
  title: string;
  /** Shown instead of the content when the section has nothing. */
  empty?: string;
  isEmpty?: boolean;
  /** A short line under the heading, such as where the items come from. */
  hint?: string;
  children?: ReactNode;
}

/** A headed section of an item page's main column, with an empty line when it has nothing. */
export function DetailSection({
  title,
  empty,
  isEmpty = false,
  hint,
  children,
}: DetailSectionProps) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="flex min-w-0 flex-col gap-2">
      <h2
        id={headingId}
        className="text-foreground border-border border-b pb-1 text-sm font-semibold"
      >
        {title}
      </h2>
      {hint && <p className="text-muted-foreground text-xs">{hint}</p>}
      {isEmpty ? <p className="text-muted-foreground text-sm">{empty}</p> : children}
    </section>
  );
}

/** The editor never changes a read-only text, so its change callback has nothing to do. */
const ignoreChange = (): undefined => undefined;

/**
 * A long text of an item, such as a description or a policy's body, in its
 * own section. The texts are Markdown, so the shared editor renders them
 * read-only: headings, lists and tables read as they were written. Nothing
 * shows when the text is blank. Only a text whose mentions are stored turns
 * `mentions` on: in any other text a chip would promise a link that the
 * mentioned item never shows.
 */
export function DetailMarkdown({
  title,
  markdown,
  mentions = false,
}: {
  title: string;
  markdown: string | null;
  mentions?: boolean;
}) {
  if (!markdown?.trim()) return null;
  return (
    <DetailSection title={title}>
      <MarkdownEditor value={markdown} onChange={ignoreChange} readOnly mentions={mentions} />
    </DetailSection>
  );
}

/** One row of a linked-items list: the key link, the name, and a trailing chip. */
export function LinkedItemRow({
  link,
  name,
  trailing,
  lang,
}: {
  link: ReactNode;
  name: ReactNode;
  trailing?: ReactNode;
  /** The language of the name when it differs from the page's, as ISO's English titles. */
  lang?: string;
}) {
  return (
    <li className="flex items-center gap-3 py-2">
      <span className="shrink-0">{link}</span>
      <span lang={lang} className="text-foreground min-w-0 flex-1 truncate text-sm">
        {name}
      </span>
      {trailing && <span className="shrink-0">{trailing}</span>}
    </li>
  );
}

/** The rows of a linked-items section, divided by hairlines. */
export function LinkedItemList({ children }: { children: ReactNode }) {
  return <ul className="divide-border flex flex-col divide-y">{children}</ul>;
}

/** Placeholder rows while a linked-items section loads. */
export function LinkedItemsSkeleton() {
  return (
    <div className="flex flex-col gap-2" aria-busy="true">
      <Skeleton className="h-8 w-full" />
      <Skeleton className="h-8 w-2/3" />
    </div>
  );
}

interface LinkedQuerySectionProps<T> {
  title: string;
  empty: string;
  hint?: string;
  query: {
    data?: { data?: T[] | null } | undefined;
    isPending: boolean;
    isError: boolean;
    isFetching: boolean;
    refetch: () => unknown;
  };
  renderItem: (item: T) => ReactNode;
}

/**
 * A section of items read through their own query, such as the risks a
 * control treats: placeholders while it loads, the error with a retry when
 * it fails, the empty line when it has none.
 */
export function LinkedQuerySection<T>({
  title,
  empty,
  hint,
  query,
  renderItem,
}: LinkedQuerySectionProps<T>) {
  const items = query.data?.data ?? [];
  return (
    <DetailSection title={title} hint={hint}>
      {query.isPending ? (
        <LinkedItemsSkeleton />
      ) : query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : items.length === 0 ? (
        <p className="text-muted-foreground text-sm">{empty}</p>
      ) : (
        <LinkedItemList>{items.map(renderItem)}</LinkedItemList>
      )}
    </DetailSection>
  );
}

/** The item page while its item is read. */
export function DetailLoading({ register }: { register: DetailRegister }) {
  return (
    <DetailFrame register={register}>
      <div className="flex flex-col gap-6" aria-busy="true">
        <Skeleton className="h-12 w-2/3" />
        <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <Skeleton className="h-72 w-full" />
          <Skeleton className="h-72 w-full" />
        </div>
      </div>
    </DetailFrame>
  );
}

/**
 * The item page when no item answers to the reference: a mistyped or old
 * link, or an item deleted since. It says the same for an item of another
 * organization, which the server answers the same way.
 */
export function DetailNotFound({ register }: { register: DetailRegister }) {
  const t = useTranslations("compliance.detail");
  const router = useRouter();
  return (
    <DetailFrame register={register}>
      <EmptyState
        title={t("notFoundTitle")}
        description={t("notFoundDescription")}
        action={
          <Button type="button" variant="outline" onClick={() => router.push(register.href)}>
            <ArrowLeft aria-hidden />
            {t("backTo", { register: register.label })}
          </Button>
        }
      />
    </DetailFrame>
  );
}

/** The item page when reading the item failed, with a retry. */
export function DetailLoadError({
  register,
  isRetrying,
  onRetry,
}: {
  register: DetailRegister;
  isRetrying: boolean;
  onRetry: () => void;
}) {
  const tRegister = useTranslations("compliance.register");
  return (
    <DetailFrame register={register}>
      <ComplianceLoadError
        message={tRegister("detailLoadError")}
        isRetrying={isRetrying}
        onRetry={onRetry}
      />
    </DetailFrame>
  );
}
