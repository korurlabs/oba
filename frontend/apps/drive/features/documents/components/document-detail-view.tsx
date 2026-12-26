"use client";

import { useState } from "react";
import { useLocale, useTranslations } from "next-intl";
import { toast } from "sonner";
import { ArrowLeft, Copy, Download, FileUp, Pencil, SquarePen, Trash2 } from "lucide-react";
import { isApiError } from "@oba/shared/api/axios";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { ConfirmDialog } from "@oba/ui/sky/confirm-dialog";
import { Panel, PanelRow } from "@/components/panel";
import { FolderBreadcrumb } from "@/features/document-folders/components/folder-breadcrumb";
import { useDocumentFolders } from "@/features/document-folders/hooks/use-document-folders";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import { DocumentTemplatePreviewContent } from "@/features/document-templates/components/document-template-preview-dialog";
import { useDocumentTemplate } from "@oba/shared/features/document-templates/hooks/use-document-templates";
import { useDeleteDocument, useDocument } from "@oba/shared/features/documents/hooks/use-documents";
import { useEditedText } from "../hooks/use-edited-text";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { formatFileSize, isEditableInOffice } from "../lib/document-file";
import { isFileDocument, type DocumentDetail } from "@oba/shared/features/documents/schemas";
import { MentionedInPanel } from "@oba/shared/features/mentions";
import { DocumentEditDialog } from "./document-edit-dialog";
import { FileTypeIcon } from "./file-type-icon";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { otakRelationUrl } from "@/lib/otak-links";
import { DocumentFilesDialog } from "./document-files-dialog";

/** The CLI command that saves a document's HTML locally, to edit and upload it again. */
export function documentDownloadCommand(documentId: string): string {
  return `oba drive download ${documentId}`;
}

/**
 * One document, below the way to it through the folders: its PDF large, and beside it the relation, the legal entity,
 * the type, the language, the source template and the last change; the CLI
 * command to edit its content; the mails a PDF copy of it went out with; and
 * what mentions the document.
 * Every member with Drive access edits, replaces the files of and deletes a
 * document. A stored file shows its file to download in place of the PDF,
 * and offers no edit or replacement, which the server refuses for it.
 */
export function DocumentDetailView({ documentId }: { documentId: string }) {
  const t = useTranslations("documents");
  const tErrors = useTranslations("errors");
  const document = useDocument(documentId);
  const data = document.data?.data;

  if (data) {
    return <DocumentDetailContent document={data} />;
  }

  if (document.isError) {
    if (isApiError(document.error, "DOC_NOT_002")) {
      return (
        <EmptyState
          title={t("detail.notFoundTitle")}
          description={t("detail.notFoundDescription")}
          action={
            <Button asChild variant="outline">
              <Link href="/documents">
                <ArrowLeft aria-hidden="true" />
                {t("detail.back")}
              </Link>
            </Button>
          }
        />
      );
    }
    return (
      <LoadError
        title={t("detail.loadError")}
        message={documentErrorText(document.error, t, "errors.loadHint")}
        retryLabel={tErrors("tryAgain")}
        onRetry={() => void document.refetch()}
      />
    );
  }

  return <TableLoading label={t("detail.loading")} />;
}

function DocumentDetailContent({ document }: { document: DocumentDetail }) {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const router = useRouter();
  const { formatDateTime } = useDateFormat();
  const editedText = useEditedText();
  const deleteDocument = useDeleteDocument();
  const folders = useDocumentFolders();
  const [editOpen, setEditOpen] = useState(false);
  const [filesOpen, setFilesOpen] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const isFile = isFileDocument(document);

  const handleDelete = async () => {
    await deleteDocument.mutateAsync(document.id);
    router.replace(documentFolderHref(document.folderId));
  };

  return (
    <div className="flex flex-col gap-4">
      {/* Until the folders load, or if they fail to, the trail holds the root alone; the page does not depend on them. */}
      <FolderBreadcrumb
        folders={folders.data?.data ?? []}
        folderId={document.folderId}
        current={document.title}
      />
      <PageHeading
        title={document.title}
        titleField={<h1 className="text-[21px] leading-tight wrap-anywhere">{document.title}</h1>}
        description={
          <div className="flex flex-wrap items-center gap-2">
            {document.type && (
              <Badge variant="secondary">{tTemplates(`types.${document.type}`)}</Badge>
            )}
            {document.language && (
              <Badge variant="outline">{tTemplates(`languages.${document.language}`)}</Badge>
            )}
            {!isFile && !document.ready && <Badge variant="warning">{t("detail.noFiles")}</Badge>}
            <span
              className="text-muted-foreground text-sm tabular-nums"
              title={formatDateTime(document.updatedAt)}
            >
              {t("detail.edited", { text: editedText(document.updatedAt, document.updatedBy) })}
            </span>
          </div>
        }
        actions={
          <>
            {!isFile && (
              <>
                <Button variant="outline" onClick={() => setEditOpen(true)}>
                  <Pencil aria-hidden="true" />
                  {t("detail.edit")}
                </Button>
                <Button variant="outline" onClick={() => setFilesOpen(true)}>
                  <FileUp aria-hidden="true" />
                  {t("detail.replaceFiles")}
                </Button>
              </>
            )}
            <Button
              variant="outline"
              disabled={deleteDocument.isPending}
              onClick={() => setConfirmOpen(true)}
            >
              <Trash2 aria-hidden="true" />
              {deleteDocument.isPending ? t("detail.deleting") : t("detail.delete")}
            </Button>
          </>
        }
      />

      <div className="grid items-start gap-4 lg:grid-cols-3">
        {isFile ? (
          <DocumentFileCard document={document} />
        ) : (
          <Panel title={t("detail.preview")} className="lg:col-span-2">
            <DocumentTemplatePreviewContent
              template={{ name: document.title, pdfUrl: document.pdfUrl }}
              noFilesText={t("detail.previewNoFiles")}
            />
          </Panel>
        )}

        <div className="flex flex-col gap-4">
          <DocumentDetailsCard document={document} />
          {!isFile && <DocumentContentCard document={document} />}
        </div>
      </div>

      <DocumentSnapshotsCard document={document} />
      <MentionedInPanel type="DOCUMENT" id={document.id} />

      {!isFile && (
        <>
          <DocumentEditDialog document={document} open={editOpen} onOpenChange={setEditOpen} />
          <DocumentFilesDialog
            documentId={document.id}
            open={filesOpen}
            onOpenChange={setFilesOpen}
          />
        </>
      )}
      <ConfirmDialog
        open={confirmOpen}
        onOpenChange={setConfirmOpen}
        title={t("deleteTitle")}
        description={t("deleteConfirm", { title: document.title })}
        confirmLabel={t("deleteAction")}
        cancelLabel={t("form.cancel")}
        destructive
        onConfirm={handleDelete}
        describeError={(error) => documentErrorText(error, t, "toast.deleteError")}
      />
    </div>
  );
}

/**
 * The relation, legal entity, type, language, source template and timestamps
 * of a document. The relation links to its page in Otak for a member who can
 * open Otak, and is plain text for anyone else.
 */
function DocumentDetailsCard({ document }: { document: DocumentDetail }) {
  const t = useTranslations("documents");
  const canOpenRelation = useCanReadRelations();
  const tTemplates = useTranslations("documentTemplates");
  const { formatDateTime } = useDateFormat();
  const editedText = useEditedText();
  const template = useDocumentTemplate(document.templateId ?? "", {
    enabled: document.templateId !== null,
  });

  return (
    <Panel title={t("detail.details")}>
      <dl>
        <PanelRow label={t("detail.relation")}>
          {isFileDocument(document) ? null : document.relationId && canOpenRelation ? (
            <a href={otakRelationUrl(document.relationId)} className="hover:underline">
              {document.relationName ?? t("noRelation")}
            </a>
          ) : document.relationId ? (
            (document.relationName ?? t("noRelation"))
          ) : (
            <span className="text-muted-foreground">{t("noRelation")}</span>
          )}
        </PanelRow>
        <PanelRow label={t("detail.legalEntity")}>{document.legalEntityShortName}</PanelRow>
        <PanelRow label={t("detail.type")}>
          {document.type && tTemplates(`types.${document.type}`)}
        </PanelRow>
        <PanelRow label={t("detail.language")}>
          {document.language && tTemplates(`languages.${document.language}`)}
        </PanelRow>
        <PanelRow label={t("detail.template")}>
          {document.templateId === null ? (
            <span className="text-muted-foreground">{t("detail.noTemplate")}</span>
          ) : (
            (template.data?.data?.name ??
            (template.isError ? (
              <span className="text-muted-foreground">{t("detail.templateUnavailable")}</span>
            ) : (
              <span className="text-muted-foreground">{t("detail.templateLoading")}</span>
            )))
          )}
        </PanelRow>
        <PanelRow label={t("detail.lastEdited")}>
          <span title={formatDateTime(document.updatedAt)}>
            {editedText(document.updatedAt, document.updatedBy)}
          </span>
        </PanelRow>
        <PanelRow label={t("detail.created")}>{formatDateTime(document.createdAt)}</PanelRow>
      </dl>
    </Panel>
  );
}

/**
 * The stored file of a FILE document: its name with the icon of its
 * extension, its type and size, its last change in the library it was
 * imported from, the download under its original name, and for a Word or
 * Excel file the office editor that changes it in place.
 */
function DocumentFileCard({ document }: { document: DocumentDetail }) {
  const t = useTranslations("documents");
  const locale = useLocale();
  const { formatDateTime } = useDateFormat();

  return (
    <Panel title={t("detail.file")} className="lg:col-span-2" bodyClassName="flex flex-col gap-4">
      <div className="flex min-w-0 items-center gap-2">
        <FileTypeIcon
          fileName={document.fileName}
          className="text-muted-foreground size-5 shrink-0"
        />
        <span className="min-w-0 font-medium wrap-anywhere">{document.fileName}</span>
      </div>
      <dl>
        <PanelRow label={t("detail.fileType")}>{document.contentType}</PanelRow>
        <PanelRow label={t("detail.fileSize")}>
          {document.fileSize !== null && formatFileSize(document.fileSize, locale)}
        </PanelRow>
        <PanelRow label={t("detail.sourceModifiedAt")}>
          {document.sourceModifiedAt && formatDateTime(document.sourceModifiedAt)}
        </PanelRow>
        <PanelRow label={t("detail.sourceModifiedBy")}>{document.sourceModifiedBy}</PanelRow>
      </dl>
      {document.fileUrl ? (
        <div className="flex flex-wrap gap-2">
          {isEditableInOffice(document) && (
            <Button asChild size="sm">
              <Link href={`/documents/${document.id}/edit`}>
                <SquarePen aria-hidden="true" />
                {t("editor.open")}
              </Link>
            </Button>
          )}
          <Button asChild variant="outline" size="sm">
            <a href={document.fileUrl}>
              <Download aria-hidden="true" />
              {t("detail.downloadFile")}
            </a>
          </Button>
        </div>
      ) : (
        <p className="text-muted-foreground">{t("detail.noFilesHint")}</p>
      )}
    </Panel>
  );
}

/**
 * The files of a document and how to edit them: the PDF and the HTML to open
 * or save, and the CLI command that downloads the HTML to edit and upload
 * again.
 */
function DocumentContentCard({ document }: { document: DocumentDetail }) {
  const t = useTranslations("documents");
  const command = documentDownloadCommand(document.id);

  const copyCommand = () => {
    navigator.clipboard.writeText(command).then(
      () => toast.success(t("detail.commandCopied")),
      (error: unknown) => {
        console.error("[document-page] the CLI command could not be copied:", error);
        toast.error(t("detail.commandCopyError"));
      }
    );
  };

  return (
    <Panel title={t("detail.content")} bodyClassName="flex flex-col gap-4">
      {document.pdfUrl || document.htmlUrl ? (
        <div className="flex flex-wrap gap-2">
          {document.pdfUrl && (
            <Button asChild variant="outline" size="sm">
              <a href={document.pdfUrl} target="_blank" rel="noopener noreferrer">
                <Download aria-hidden="true" />
                {t("detail.downloadPdf")}
              </a>
            </Button>
          )}
          {document.htmlUrl && (
            <Button asChild variant="outline" size="sm">
              <a href={document.htmlUrl} target="_blank" rel="noopener noreferrer">
                <Download aria-hidden="true" />
                {t("detail.downloadHtml")}
              </a>
            </Button>
          )}
        </div>
      ) : (
        <p className="text-muted-foreground">{t("detail.noFilesHint")}</p>
      )}
      <div className="flex flex-col gap-1">
        <p className="text-muted-foreground">{t("detail.commandHint")}</p>
        <div className="flex items-center gap-2">
          <code className="bg-muted min-w-0 flex-1 truncate rounded px-2 py-1 font-mono text-xs">
            {command}
          </code>
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={t("detail.copyCommand")}
            onClick={copyCommand}
          >
            <Copy aria-hidden="true" />
          </Button>
        </div>
      </div>
    </Panel>
  );
}

/**
 * The PDF copies of the document that went out with mails, newest first,
 * each with the outreach that sends the mail. A copy keeps what the relation
 * received, whatever the document became afterwards.
 */
function DocumentSnapshotsCard({ document }: { document: DocumentDetail }) {
  const t = useTranslations("documents");
  const { formatDateTime } = useDateFormat();

  return (
    <Panel title={t("detail.snapshots", { count: document.snapshots.length })}>
      {document.snapshots.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("detail.noSnapshots")}</p>
      ) : (
        <ul className="divide-y divide-dashed">
          {document.snapshots.map((snapshot) => (
            <li
              key={snapshot.attachmentId}
              className="flex flex-wrap items-center justify-between gap-2 py-2"
            >
              <span className="min-w-0 wrap-anywhere">
                {snapshot.outreachTitle ?? (
                  <span className="text-muted-foreground">{t("detail.mailWithoutOutreach")}</span>
                )}
              </span>
              <span className="text-muted-foreground tabular-nums">
                {formatDateTime(snapshot.createdAt)}
              </span>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
