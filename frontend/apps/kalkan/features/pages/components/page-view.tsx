"use client";

import { useState } from "react";
import { useLocale, useTranslations } from "next-intl";
import { RotateCcw } from "lucide-react";
import { isApiError } from "@oba/shared/api/axios";
import { MentionedInPanel } from "@oba/shared/features/mentions";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Alert, AlertDescription } from "@oba/ui/sky/alert";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { ToggleGroup, ToggleGroupItem } from "@oba/ui/sky/toggle-group";
import { descendantCountOf } from "@/features/sections/lib/tree-moves";
import { useIsOrganizationMember } from "@/hooks/use-is-organization-admin";
import { pageHref, sectionHref } from "@/lib/routes";
import { useLeaveGuard } from "../hooks/use-leave-guard";
import { usePageDraft } from "../hooks/use-page-draft";
import {
  useDeletePage,
  usePage,
  usePageTree,
  useRestorePage,
  useTrash,
  useUpdatePage,
} from "../hooks/use-pages";
import { pageErrorText } from "../lib/page-error";
import { contentLocaleOf } from "../lib/page-tree";
import {
  isLevelAtLeast,
  KalkanLevel,
  KalkanLocaleSchema,
  PAGE_LIMITS,
  type KalkanLocale,
  type PageDetail,
} from "../schemas";
import { appendToBody, isVersionConflict } from "../schemas/page-form";
import { DeletePageDialog } from "./delete-page-dialog";
import { PageActionsMenu } from "./page-actions-menu";
import { PageAttachmentsCard } from "./page-attachments-card";
import { PageBreadcrumbs } from "./page-breadcrumbs";
import { VersionConflictNotice } from "./page-edit-view";
import { EditablePageBody, PageMarkdownBody } from "./page-markdown-body";
import { PageSaveBar } from "./page-save-bar";
import { PageTitleField } from "./page-title-field";

/**
 * One page: its place in the tree, its title and body in the content language
 * that fits the interface (the other one when the page has no such
 * translation), its compliance mark, its attachments and what mentions it.
 * EDIT on the section lets the reader change the title and the body where they
 * stand, and adds a new subpage, the settings and delete. A page that
 * answers 404 may be in the trash; a member who can restore it gets the
 * restore here.
 */
export function PageView({ pageId }: { pageId: string }) {
  const t = useTranslations("pages");
  const tView = useTranslations("pageView");
  const page = usePage(pageId);
  const data = page.data?.data;

  if (data) {
    return <PageContent key={data.id} page={data} onReload={() => reloadPage(page.refetch)} />;
  }

  if (page.isError) {
    if (isApiError(page.error, "KLK_NOT_001")) {
      return <PageNotFound pageId={pageId} />;
    }
    if (isApiError(page.error, "KLK_SEC_001")) {
      return (
        <EmptyState title={tView("noAccess.title")} description={tView("noAccess.description")} />
      );
    }
    return (
      <LoadError
        title={t("view.loadError")}
        message={pageErrorText(page.error, t, "view.loadError")}
        onRetry={() => void page.refetch()}
        retryLabel={t("view.retry")}
      />
    );
  }

  return <TableLoading label={t("view.loading")} />;
}

/**
 * A page the server does not show: deleted, never there, or out of the
 * caller's reach, which the server answers alike. A member's trash holds the
 * deletes they may undo; when the page is one, it can be restored from here.
 */
function PageNotFound({ pageId }: { pageId: string }) {
  const t = useTranslations("pageView");
  const { formatDate } = useDateFormat();
  const isMember = useIsOrganizationMember();
  const trash = useTrash({ enabled: isMember });
  const restore = useRestorePage();
  const deleted = trash.data?.data?.find((item) => item.id === pageId);

  if (deleted) {
    const parentDeleted = isApiError(restore.error, "KLK_STA_003");
    return (
      <div className="flex flex-col gap-4">
        {parentDeleted && (
          <Alert variant="destructive">
            <AlertDescription>{t("deleted.parentFirst")}</AlertDescription>
          </Alert>
        )}
        <EmptyState
          title={t("deleted.title")}
          description={t("deleted.description", { date: formatDate(deleted.deletedAt) })}
          action={
            <Button onClick={() => restore.mutate(pageId)} disabled={restore.isPending}>
              <RotateCcw aria-hidden="true" />
              {t("deleted.restore")}
            </Button>
          }
        />
      </div>
    );
  }

  return <EmptyState title={t("notFound.title")} description={t("notFound.description")} />;
}

/** The translation shown first: the one that fits the interface, else the other one. */
function initialLocale(page: PageDetail, uiLocale: string): KalkanLocale | undefined {
  const preferred = contentLocaleOf(uiLocale);
  if (page.translations.some((translation) => translation.locale === preferred)) return preferred;
  return page.translations[0]?.locale;
}

/** Loads the page again; a failure is thrown, so the caller can show it. */
async function reloadPage(refetch: ReturnType<typeof usePage>["refetch"]): Promise<void> {
  await refetch({ throwOnError: true });
}

function PageContent({ page, onReload }: { page: PageDetail; onReload: () => Promise<void> }) {
  const t = useTranslations("pageView");
  const tForm = useTranslations("pageForm");
  const tPages = useTranslations("pages");
  const locale = useLocale();
  const router = useRouter();
  const { formatDate } = useDateFormat();
  const isMember = useIsOrganizationMember();
  const tree = usePageTree();
  const deletePage = useDeletePage();
  const updatePage = useUpdatePage();
  const [conflict, setConflict] = useState(false);
  const [reloading, setReloading] = useState(false);
  const [reloadError, setReloadError] = useState<string | null>(null);
  const [chosen, setChosen] = useState<KalkanLocale | undefined>(undefined);
  const [deleteOpen, setDeleteOpen] = useState(false);

  const pages = tree.data?.data ?? [];
  const preferred = contentLocaleOf(locale);
  // The server refuses a GUEST every write; deleting a section's root takes MANAGE.
  const canEdit = isMember && isLevelAtLeast(page.level, KalkanLevel.EDIT);
  const hasLocale = (candidate: KalkanLocale) =>
    page.translations.some((translation) => translation.locale === candidate);
  // An editor can also open a language the page does not have yet, to write it.
  const shownLocale =
    chosen && (canEdit || hasLocale(chosen)) ? chosen : initialLocale(page, locale);
  const missingLocale = KalkanLocaleSchema.options.find((option) => !hasLocale(option));
  const translation = page.translations.find((candidate) => candidate.locale === shownLocale);
  const { draft, text, change, discard } = usePageDraft(page, shownLocale);
  const title = translation?.title ?? page.slug;
  const isDirty = canEdit && draft !== null;
  useLeaveGuard(isDirty, t("leaveQuestion"));

  const titleError = !isDirty
    ? null
    : text.title.trim() === ""
      ? tForm(translation ? "errors.titleKept" : "errors.titleForBody")
      : text.title.trim().length > PAGE_LIMITS.titleMax
        ? tForm("errors.titleMax")
        : null;
  const bodyError =
    isDirty && text.body.length > PAGE_LIMITS.bodyMax ? tForm("errors.bodyMax") : null;

  // Access is set on a section's root, by whoever MANAGEs it.
  const canManageAccess =
    isMember && page.parentId === null && isLevelAtLeast(page.level, KalkanLevel.MANAGE);
  const canSeeHistory = isLevelAtLeast(page.level, KalkanLevel.VIEW);
  const canDelete =
    isMember &&
    isLevelAtLeast(page.level, page.parentId === null ? KalkanLevel.MANAGE : KalkanLevel.EDIT);

  // After a delete the reader goes back to the space, else to the parent page.
  const rootSlug = pages.find((candidate) => candidate.id === (page.rootId ?? page.id))?.slug;
  const afterDeleteHref =
    page.parentId === null ? "/" : rootSlug ? sectionHref(rootSlug) : pageHref(page.parentId);

  const confirmDelete = () => {
    deletePage.mutate(page.id, {
      onSuccess: () => {
        setDeleteOpen(false);
        router.replace(afterDeleteHref);
      },
    });
  };

  const switchLocale = async (next: KalkanLocale) => {
    if (isDirty && !window.confirm(t("switchQuestion"))) return;
    if (await dropDraft()) setChosen(next);
  };

  const discardDraft = () => {
    discard();
    setConflict(false);
    setReloadError(null);
  };

  const save = () => {
    if (!draft) return;
    updatePage.mutate(
      {
        pageId: page.id,
        // Only the language that changed; the server keeps what is not sent.
        data: {
          version: draft.version,
          translations: [{ locale: draft.locale, title: draft.title.trim(), body: draft.body }],
        },
      },
      {
        onSuccess: discardDraft,
        onError: (error) => {
          if (isVersionConflict(error)) setConflict(true);
        },
      }
    );
  };

  /** Loads the newest version in place of the draft. Tells whether it did. */
  const reload = async (): Promise<boolean> => {
    setReloading(true);
    setReloadError(null);
    try {
      await onReload();
      discardDraft();
      return true;
    } catch (error: unknown) {
      // The notice and the text stay, so the user can try the reload again.
      console.warn("[page-view] reload after a version conflict failed", error);
      setReloadError(pageErrorText(error, tPages, "view.loadError"));
      return false;
    } finally {
      setReloading(false);
    }
  };

  // After a conflict the stored text on screen is outdated as well, and a new
  // change to it would be refused again, so dropping the draft loads the page.
  const dropDraft = async (): Promise<boolean> => {
    if (conflict) return reload();
    discardDraft();
    return true;
  };

  return (
    // Laid out like a wiki page: the breadcrumb across the top, then the title
    // with the page's actions at its right and the body, in one centred column.
    // The container lets a wide table in the body grow past that column.
    <div className="@container flex flex-col gap-8">
      <PageBreadcrumbs page={page} title={title} pages={pages} />

      <div className="mx-auto flex w-full max-w-3xl flex-col gap-6">
        {conflict && (
          <VersionConflictNotice
            reloading={reloading}
            error={reloadError}
            onReload={() => void reload()}
          />
        )}

        <PageHeading
          title={title}
          titleField={
            canEdit && shownLocale ? (
              <PageTitleField
                value={text.title}
                label={t("titleLabel")}
                error={titleError}
                disabled={updatePage.isPending}
                onChange={(next) => change({ title: next })}
              />
            ) : undefined
          }
          description={
            <div className="flex flex-wrap items-center gap-2">
              {page.compliance && <Badge variant="info">{t("compliance")}</Badge>}
              {translation && (
                <span className="text-muted-foreground text-sm tabular-nums">
                  {translation.updatedByName
                    ? t("updated", {
                        date: formatDate(translation.updatedAt),
                        name: translation.updatedByName,
                      })
                    : t("updatedUnknown", { date: formatDate(translation.updatedAt) })}
                </span>
              )}
            </div>
          }
          actions={
            <>
              {(page.translations.length > 1 || !translation) && shownLocale && (
                <ToggleGroup
                  type="single"
                  variant="tinted"
                  aria-label={t("language")}
                  value={shownLocale}
                  onValueChange={(value: string) => {
                    const parsed = KalkanLocaleSchema.safeParse(value);
                    if (parsed.success) void switchLocale(parsed.data);
                  }}
                >
                  {KalkanLocaleSchema.options.map((option) => (
                    <ToggleGroupItem key={option} value={option}>
                      {option}
                    </ToggleGroupItem>
                  ))}
                </ToggleGroup>
              )}
              <PageActionsMenu
                pageId={page.id}
                canEdit={canEdit}
                canSeeHistory={canSeeHistory}
                canManageAccess={canManageAccess}
                canDelete={canDelete}
                isDeleting={deletePage.isPending}
                missingLocale={missingLocale === shownLocale ? undefined : missingLocale}
                onAddLanguage={(next) => void switchLocale(next)}
                onDelete={() => setDeleteOpen(true)}
              />
            </>
          }
        />

        {!hasLocale(preferred) && translation && shownLocale && (
          <p className="text-muted-foreground text-sm" role="note">
            {t("fallback", {
              wanted: t(`locales.${preferred}`),
              shown: t(`locales.${shownLocale}`),
            })}
          </p>
        )}

        {/* The editing toolbar appears above the text, in the room kept for it here. */}
        <article className={canEdit ? "mt-4" : undefined}>
          {canEdit && shownLocale ? (
            <EditablePageBody
              key={shownLocale}
              pageId={page.id}
              markdown={text.body}
              label={t("body")}
              placeholder={t("bodyPlaceholder")}
              disabled={updatePage.isPending}
              onChange={(body) => change({ body })}
            />
          ) : translation && translation.body.trim() !== "" ? (
            <PageMarkdownBody key={shownLocale} markdown={translation.body} label={t("body")} />
          ) : (
            <p className="text-muted-foreground text-sm">{t("emptyBody")}</p>
          )}
        </article>

        <PageAttachmentsCard
          pageId={page.id}
          upload={
            canEdit && shownLocale
              ? {
                  insertTargetLabel: t(`locales.${shownLocale}`),
                  onInsertLink: (link) => change({ body: appendToBody(text.body, link) }),
                }
              : undefined
          }
        />
        <MentionedInPanel type="KALKAN_PAGE" id={page.id} />

        {isDirty && (
          <PageSaveBar
            error={conflict ? tForm("conflict.title") : (titleError ?? bodyError)}
            canSave={titleError === null && bodyError === null && !conflict}
            isSaving={updatePage.isPending}
            isReloading={reloading}
            onSave={save}
            onDiscard={() => void dropDraft()}
          />
        )}
      </div>

      <DeletePageDialog
        open={deleteOpen}
        onOpenChange={setDeleteOpen}
        title={title}
        descendantCount={descendantCountOf(pages, page.id)}
        isDeleting={deletePage.isPending}
        onConfirm={confirmDelete}
      />
    </div>
  );
}
