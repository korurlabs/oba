"use client";

import { useEffect, useState, useSyncExternalStore, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { X } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { useDocumentTemplate } from "@oba/shared/features/document-templates/hooks/use-document-templates";
import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import { isFileDocument, type DocumentListItem } from "@oba/shared/features/documents/schemas";
import { Button } from "@oba/ui/sky/button";
import { Sheet, SheetContent, SheetDescription, SheetTitle } from "@oba/ui/sky/sheet";
import { PaperSheet, PaperSurface } from "@/components/paper-sheet";
import { ancestorsOf, documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { otakRelationUrl } from "@/lib/otak-links";
import { useFileKindText } from "../hooks/use-file-kind-text";
import { documentPageHref, fileFamily } from "../lib/document-file";
import { FileTypeTile } from "./file-type-tile";

/** Below this width the list needs the whole page, so the details open over it. */
const OVERLAY_QUERY = "(max-width: 1099px)";

function useIsOverlay(): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const query = window.matchMedia(OVERLAY_QUERY);
      query.addEventListener("change", onChange);
      return () => query.removeEventListener("change", onChange);
    },
    () => window.matchMedia(OVERLAY_QUERY).matches,
    () => false
  );
}

interface DetailsProps {
  document: DocumentListItem;
  folders: readonly DocumentFolder[];
  onClose: () => void;
}

/**
 * What the library knows of the selected file, with the ways to open it. It
 * stands beside the list, and over the page on a narrow window.
 */
export function DocumentDetailsPanel(props: DetailsProps) {
  const t = useTranslations("documents");
  const isOverlay = useIsOverlay();

  if (isOverlay) return <DetailsSheet key={props.document.id} {...props} />;
  return (
    <aside
      aria-label={t("detail.details")}
      className="bg-card flex w-80 shrink-0 flex-col border-l"
    >
      <DetailsContent {...props} />
    </aside>
  );
}

/** How long after a click a second one still makes it a double click, as Windows has it by default. */
const DOUBLE_CLICK_MS = 500;

/**
 * The details over the page. They wait until no second click can follow, as
 * the page behind them would no longer get the double click that opens a file.
 */
function DetailsSheet(props: DetailsProps) {
  const t = useTranslations("documents");
  const [open, setOpen] = useState(false);
  useEffect(() => {
    const timer = window.setTimeout(() => setOpen(true), DOUBLE_CLICK_MS);
    return () => window.clearTimeout(timer);
  }, []);

  return (
    <Sheet open={open} onOpenChange={(open) => !open && props.onClose()}>
      <SheetContent showCloseButton={false} className="w-[min(320px,100vw-2.5rem)] gap-0">
        <SheetTitle className="sr-only">{t("detail.details")}</SheetTitle>
        <SheetDescription className="sr-only">{props.document.title}</SheetDescription>
        <DetailsContent {...props} />
      </SheetContent>
    </Sheet>
  );
}

function DetailsContent({ document, folders, onClose }: DetailsProps) {
  const t = useTranslations("documents");
  const kindText = useFileKindText();
  const downloadFile = useDownloadDocumentFile();
  const isFile = isFileDocument(document);
  // A stored file without a page to open can only be downloaded.
  const openHref = documentPageHref(document);

  return (
    <div className="flex min-h-0 flex-1 flex-col overflow-auto px-[22px] py-5">
      <div className="relative shrink-0">
        <PaperSurface className="h-[150px] rounded-lg border">
          <PaperSheet
            kind={fileFamily(document) === "sheet" ? "sheet" : "text"}
            className="top-[18px] h-40 w-32 gap-[7px] px-[13px] py-3.5"
          />
        </PaperSurface>
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={t("upload.close")}
          onClick={onClose}
          className="absolute top-1.5 right-1.5"
        >
          <X aria-hidden="true" />
        </Button>
      </div>
      <div className="mt-4 flex items-start gap-[11px]">
        <FileTypeTile document={document} className="size-8 [&_svg]:size-[17px]" />
        <div className="min-w-0">
          <h2 className="text-[14.5px] leading-[1.4] wrap-anywhere">{document.title}</h2>
          <p className="text-muted-foreground mt-0.5 text-[12.5px]">{kindText(document)}</p>
        </div>
      </div>
      <div className="mt-4 flex flex-wrap gap-2">
        {openHref !== null && (
          <Button asChild className="px-[18px] text-[13px] font-semibold">
            <Link href={openHref}>{t("detail.open")}</Link>
          </Button>
        )}
        {isFile && (
          <Button
            variant={openHref === null ? "default" : "outline"}
            className="px-3.5 text-[13px]"
            onClick={() => void downloadFile(document.id)}
          >
            {t("detail.downloadFile")}
          </Button>
        )}
      </div>
      <h3 className="mt-5 mb-1.5 border-t pt-4 text-sm">{t("detail.details")}</h3>
      <DetailsList document={document} folders={folders} />
      {isFile && (
        <Link
          href={`/documents/${document.id}`}
          className="text-link mt-3.5 border-t pt-3.5 text-[13px] hover:underline"
        >
          {t("detail.allDetails")}
        </Link>
      )}
    </div>
  );
}

function DetailsList({ document, folders }: Omit<DetailsProps, "onClose">) {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const canOpenRelation = useCanReadRelations();
  const template = useDocumentTemplate(document.templateId ?? "");
  const folder = folders.find((item) => item.id === document.folderId);
  const location = folder
    ? [...ancestorsOf(folders, folder.id), folder].map((item) => item.name).join(" / ")
    : t("title");
  const relationName = document.relationName ?? t("noRelation");

  return (
    <dl className="text-[13px] leading-[1.45]">
      <Detail label={t("columns.updatedBy")}>
        {document.updatedBy?.displayName ?? t("modified.unknownEditor")}
      </Detail>
      <Detail label={t("columns.updatedAt")}>
        <span className="font-mono text-xs">{formatDateTime(document.updatedAt)}</span>
      </Detail>
      <Detail label={t("detail.location")}>
        <Link
          href={documentFolderHref(folder?.id ?? null)}
          className="text-link wrap-anywhere hover:underline"
        >
          {location}
        </Link>
      </Detail>
      <Detail label={t("detail.relation")}>
        {document.relationId === null ? (
          <span className="text-muted-foreground">{t("notLinked")}</span>
        ) : canOpenRelation ? (
          <a href={otakRelationUrl(document.relationId)} className="text-link hover:underline">
            {relationName}
          </a>
        ) : (
          relationName
        )}
      </Detail>
      {document.legalEntityShortName && (
        <Detail label={t("detail.legalEntity")}>{document.legalEntityShortName}</Detail>
      )}
      {document.type && (
        <Detail label={t("detail.type")}>{tTemplates(`types.${document.type}`)}</Detail>
      )}
      {document.language && (
        <Detail label={t("detail.language")}>{tTemplates(`languages.${document.language}`)}</Detail>
      )}
      {document.templateId !== null && (
        <Detail label={t("detail.template")}>
          {template.data?.data?.name ??
            t(template.isError ? "detail.templateUnavailable" : "detail.templateLoading")}
        </Detail>
      )}
    </dl>
  );
}

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-1.5">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="wrap-anywhere">{children}</dd>
    </div>
  );
}
