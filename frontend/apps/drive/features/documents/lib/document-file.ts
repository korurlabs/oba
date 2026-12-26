import {
  File,
  FileArchive,
  FileAudio,
  FileImage,
  FileSpreadsheet,
  FileText,
  FileVideo,
  Presentation,
  type LucideIcon,
} from "lucide-react";
import {
  DOCUMENT_LIMITS,
  DocumentKind,
  type DocumentListItem,
} from "@oba/shared/features/documents/schemas";

/** The icon of each family of files, by the extensions a library usually holds. */
const ICON_BY_EXTENSION: Partial<Record<string, LucideIcon>> = {
  pdf: FileText,
  doc: FileText,
  docx: FileText,
  odt: FileText,
  rtf: FileText,
  txt: FileText,
  md: FileText,
  xls: FileSpreadsheet,
  xlsx: FileSpreadsheet,
  xlsm: FileSpreadsheet,
  ods: FileSpreadsheet,
  csv: FileSpreadsheet,
  ppt: Presentation,
  pptx: Presentation,
  odp: Presentation,
  png: FileImage,
  jpg: FileImage,
  jpeg: FileImage,
  gif: FileImage,
  svg: FileImage,
  webp: FileImage,
  zip: FileArchive,
  rar: FileArchive,
  "7z": FileArchive,
  mp3: FileAudio,
  wav: FileAudio,
  mp4: FileVideo,
  mov: FileVideo,
};

/** The extension of a file name, lower case; empty without one. */
export function fileExtension(fileName: string): string {
  const dot = fileName.lastIndexOf(".");
  return dot <= 0 ? "" : fileName.slice(dot + 1).toLowerCase();
}

/** The icon of a stored file by its extension; a plain file icon for an unknown or missing one. */
export function fileIconFor(fileName: string | null): LucideIcon {
  return ICON_BY_EXTENSION[fileExtension(fileName ?? "")] ?? File;
}

/**
 * The page a click on a document opens: the office editor for a Word or Excel
 * file, the document's own page for one written in the app. Null for any other
 * stored file, which has no page to open and downloads instead.
 */
export function documentPageHref(
  document: Pick<DocumentListItem, "id" | "kind" | "fileName" | "fileSize">
): string | null {
  if (isEditableInOffice(document)) return `/documents/${document.id}/edit`;
  return document.kind === DocumentKind.FILE ? null : `/documents/${document.id}`;
}

/** The families of files the library tells apart by colour; anything else stays neutral. */
export type FileFamily = "text" | "pdf" | "sheet" | "other";

/** The family of a document: one written in the app counts as text, a stored file by its extension. */
export function fileFamily(document: Pick<DocumentListItem, "kind" | "fileName">): FileFamily {
  if (document.kind !== DocumentKind.FILE) return "text";
  const extension = fileExtension(document.fileName ?? "");
  if (extension === "pdf") return "pdf";
  const icon = ICON_BY_EXTENSION[extension];
  if (icon === FileText) return "text";
  return icon === FileSpreadsheet ? "sheet" : "other";
}

const SIZE_UNITS = ["B", "KB", "MB", "GB"] as const;

/**
 * A size in bytes as people read it, in steps of 1024 with at most one
 * decimal in the number format of `locale`: "512 B", "47,1 KB", "1.2 MB".
 */
export function formatFileSize(bytes: number, locale: string): string {
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < SIZE_UNITS.length - 1) {
    value /= 1024;
    unit += 1;
  }
  const number = new Intl.NumberFormat(locale, { maximumFractionDigits: unit === 0 ? 0 : 1 });
  return `${number.format(value)} ${SIZE_UNITS[unit]}`;
}

/** The extensions the office editor opens and saves in place; other formats would need a conversion. */
const OFFICE_EDITABLE_EXTENSIONS: ReadonlySet<string> = new Set(["docx", "xlsx"]);

/**
 * Whether the office editor opens this document: a stored FILE of type docx
 * or xlsx of at most 100 MiB. The server checks the same rules and refuses
 * any other document with `DOC_VAL_008`, so this only decides whether to
 * offer the editor.
 */
export function isEditableInOffice(
  document: Pick<DocumentListItem, "kind" | "fileName" | "fileSize">
): boolean {
  if (document.kind !== DocumentKind.FILE) return false;
  if (document.fileName === null || document.fileSize === null) return false;
  if (document.fileSize > DOCUMENT_LIMITS.editorFileMaxBytes) return false;
  return OFFICE_EDITABLE_EXTENSIONS.has(fileExtension(document.fileName));
}
