"use client";

import { MarkdownEditor } from "@oba/shared/components/markdown-editor-lazy";
import type { MarkdownEditorComponents } from "@oba/shared/components/markdown-editor-components";
import { Button } from "@oba/ui/sky/button";
import { useEditorFileUpload } from "../hooks/use-page-attachments";

/** The editor never changes a read-only body, so its change callback has nothing to do. */
const ignoreChange = (): undefined => undefined;

/** The editor's toolbar and link popover use the Sky button, as the rest of the page does. */
const EDITOR_COMPONENTS: Partial<MarkdownEditorComponents> = { Button };

/**
 * A page's Markdown body rendered read-only by the shared editor, so a page
 * reads exactly as its editor will show it. The `page-reading` class gives it
 * reading type and spacing (`app/page-reading.css`).
 */
export function PageMarkdownBody({ markdown, label }: { markdown: string; label: string }) {
  return (
    <section aria-label={label}>
      <MarkdownEditor
        value={markdown}
        onChange={ignoreChange}
        readOnly
        mentions
        className="page-reading"
      />
    </section>
  );
}

/** The same body for someone who may edit it: it looks as it reads, and typing changes it. */
export function EditablePageBody({
  pageId,
  markdown,
  label,
  placeholder,
  disabled,
  onChange,
}: {
  pageId: string;
  markdown: string;
  label: string;
  placeholder: string;
  disabled: boolean;
  onChange: (markdown: string) => void;
}) {
  const uploadFile = useEditorFileUpload(pageId);

  return (
    <section aria-label={label}>
      <MarkdownEditor
        value={markdown}
        onChange={onChange}
        inPlace
        mentions
        placeholder={placeholder}
        disabled={disabled}
        onFileUpload={uploadFile}
        components={EDITOR_COMPONENTS}
        className="page-reading"
      />
    </section>
  );
}
