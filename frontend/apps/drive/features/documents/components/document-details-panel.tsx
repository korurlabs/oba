"use client";

import { useTranslations } from "next-intl";
import { X } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { useDocumentTemplate } from "@oba/shared/features/document-templates/hooks/use-document-templates";
import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import { isFileDocument, type DocumentListItem } from "@oba/shared/features/documents/schemas";
import { Button } from "@oba/ui/sky/button";
import { DetailsFrame, DetailsRow } from "@/components/details-frame";
import { PaperSheet, PaperSurface } from "@/components/paper-sheet";
import { ancestorsOf, documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { otakRelationUrl } from "@/lib/otak-links";
import { useFileKindText } from "../hooks/use-file-kind-text";
import { documentPageHref, fileFamily } from "../lib/document-file";
import { FileTypeTile } from "./file-type-tile";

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
  return (
    <DetailsFrame
      // The details over the page wait again for the double click of another file.
      key={props.document.id}
      label={t("detail.details")}
      subject={props.document.title}
      hasDoubleClick
      onClose={props.onClose}
    >
      <DetailsContent {...props} />
    </DetailsFrame>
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
    <>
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
    </>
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
      <DetailsRow label={t("columns.updatedBy")}>
        {document.updatedBy?.displayName ?? t("modified.unknownEditor")}
      </DetailsRow>
      <DetailsRow label={t("columns.updatedAt")}>
        <span className="font-mono text-xs">{formatDateTime(document.updatedAt)}</span>
      </DetailsRow>
      <DetailsRow label={t("detail.location")}>
        <Link
          href={documentFolderHref(folder?.id ?? null)}
          className="text-link wrap-anywhere hover:underline"
        >
          {location}
        </Link>
      </DetailsRow>
      <DetailsRow label={t("detail.relation")}>
        {document.relationId === null ? (
          <span className="text-muted-foreground">{t("notLinked")}</span>
        ) : canOpenRelation ? (
          <a href={otakRelationUrl(document.relationId)} className="text-link hover:underline">
            {relationName}
          </a>
        ) : (
          relationName
        )}
      </DetailsRow>
      {document.legalEntityShortName && (
        <DetailsRow label={t("detail.legalEntity")}>{document.legalEntityShortName}</DetailsRow>
      )}
      {document.type && (
        <DetailsRow label={t("detail.type")}>{tTemplates(`types.${document.type}`)}</DetailsRow>
      )}
      {document.language && (
        <DetailsRow label={t("detail.language")}>
          {tTemplates(`languages.${document.language}`)}
        </DetailsRow>
      )}
      {document.templateId !== null && (
        <DetailsRow label={t("detail.template")}>
          {template.data?.data?.name ??
            t(template.isError ? "detail.templateUnavailable" : "detail.templateLoading")}
        </DetailsRow>
      )}
    </dl>
  );
}
