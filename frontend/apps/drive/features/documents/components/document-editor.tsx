"use client";

import { useEffect, useId, useState } from "react";
import Script from "next/script";
import { useTranslations } from "next-intl";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, RotateCw } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { useDocumentEditor } from "../hooks/use-document-editor";
import { DOCUMENT_KEYS, useDocument } from "@oba/shared/features/documents/hooks/use-documents";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { DocumentEditorMode } from "@oba/shared/features/documents/schemas";

/** The part of the editor's script API this page uses. */
interface DocsEditorInstance {
  destroyEditor: () => void;
}

interface DocsApi {
  DocEditor: new (containerId: string, config: Record<string, unknown>) => DocsEditorInstance;
}

declare global {
  interface Window {
    DocsAPI?: DocsApi;
  }
}

/**
 * The editor server saves a file only after the last editor closes it, some
 * seconds after this page is left, so the document is fetched once more
 * after that delay to show the saved size and change.
 */
const SAVED_FILE_REFETCH_DELAY_MS = 30_000;

/** Where the editor server serves the script that starts an editor. */
export function editorScriptUrl(documentServerUrl: string): string {
  return `${documentServerUrl}/web-apps/apps/api/documents/api.js`;
}

/**
 * A document open in the office editor, filling the shell edge to edge below
 * its title and a link back to its page. The signed config comes from the
 * server for every visit; the editor's script is loaded from the editor server and starts the
 * editor in the frame it draws. Any failure (the config refused, the script
 * not loaded, the editor reporting an error) replaces the editor with an
 * error and "Reload page": a full page load passes through the Access login
 * of the Drive host when that session expired, which also covers the editor.
 */
export function DocumentEditor({
  documentId,
  mode = DocumentEditorMode.EDIT,
}: {
  documentId: string;
  mode?: DocumentEditorMode;
}) {
  const t = useTranslations("documents");
  const containerId = `document-editor-${useId().replace(/[^a-zA-Z0-9-]/g, "")}`;
  const queryClient = useQueryClient();
  const organizationId = useOrganizationId();
  const editor = useDocumentEditor(documentId, mode);
  const document = useDocument(documentId);
  const [docsApi, setDocsApi] = useState<DocsApi | null>(null);
  const [scriptFailed, setScriptFailed] = useState(false);
  const [editorFailed, setEditorFailed] = useState(false);
  const editorData = editor.data?.data;

  useEffect(() => {
    // A failed editor is destroyed by this effect's cleanup before the error replaces its frame.
    if (!docsApi || !editorData || editorFailed) return;
    // The constructor throws only when the page itself is broken (no container,
    // a malformed config); that error reaches the route's error boundary.
    const instance = new docsApi.DocEditor(containerId, {
      ...editorData.config,
      events: {
        onError: (event: unknown) => {
          console.error("[document-editor] the editor reported an error:", event);
          setEditorFailed(true);
        },
      },
    });
    return () => {
      instance.destroyEditor();
    };
  }, [docsApi, editorData, editorFailed, containerId]);

  // Leaving the editor closes its session, after which the server stores the edited file.
  useEffect(() => {
    if (!organizationId) return;
    const refresh = () => {
      void queryClient.invalidateQueries({
        queryKey: DOCUMENT_KEYS.detail(organizationId, documentId),
      });
      void queryClient.invalidateQueries({ queryKey: DOCUMENT_KEYS.lists(organizationId) });
    };
    return () => {
      refresh();
      window.setTimeout(refresh, SAVED_FILE_REFETCH_DELAY_MS);
    };
  }, [queryClient, organizationId, documentId]);

  const errorText = editor.isError
    ? documentErrorText(editor.error, t, "editor.loadFailed")
    : scriptFailed || editorFailed
      ? t("editor.loadFailed")
      : null;

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="flex min-w-0 items-center gap-3 border-b px-2 py-1.5">
        <Button asChild variant="ghost" size="sm">
          <Link href={`/documents/${documentId}`}>
            <ArrowLeft aria-hidden="true" />
            {t("editor.back")}
          </Link>
        </Button>
        <h1 className="min-w-0 text-lg leading-snug font-medium wrap-anywhere">
          {document.data?.data?.title}
        </h1>
      </div>
      {editorData && (
        <Script
          src={editorScriptUrl(editorData.documentServerUrl)}
          strategy="afterInteractive"
          onReady={() => {
            if (window.DocsAPI) {
              setDocsApi(window.DocsAPI);
              return;
            }
            console.error("[document-editor] the editor script loaded without DocsAPI");
            setScriptFailed(true);
          }}
          onError={(error: unknown) => {
            console.error("[document-editor] the editor script could not load:", error);
            setScriptFailed(true);
          }}
        />
      )}
      {errorText !== null ? (
        <div className="p-4">
          <EmptyState
            title={t("editor.errorTitle")}
            description={errorText}
            action={
              <Button variant="outline" onClick={() => window.location.reload()}>
                <RotateCw aria-hidden="true" />
                {t("editor.reload")}
              </Button>
            }
          />
        </div>
      ) : (
        <div className="relative min-h-0 flex-1 overflow-hidden">
          {docsApi === null && (
            <div className="absolute inset-0 p-4">
              <TableLoading label={t("editor.loading")} />
            </div>
          )}
          {/* The editor replaces this element with its frame, so React renders nothing inside it. */}
          <div id={containerId} className="h-full" />
        </div>
      )}
    </div>
  );
}
