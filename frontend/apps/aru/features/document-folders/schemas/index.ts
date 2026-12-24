import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import { documentUserSchema } from "@oba/shared/features/documents/schemas";

// ── Constants ───────────────────────────────────────────────────────

/** The limits the server validates on a folder name; the form checks the same ones first. */
export const DOCUMENT_FOLDER_LIMITS = {
  nameMax: 255,
} as const;

/** A folder name is a single path segment, so it holds no slash or backslash. */
const FOLDER_NAME_PATTERN = /^[^/\\]*$/;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * A new folder. A null `parentId` places it at the root. The server stores the
 * name trimmed and refuses a name a sibling already has, case ignored.
 */
export const documentFolderCreateRequestSchema = z.object({
  name: z.string(),
  parentId: z.string().nullable(),
});

/** A new name; the folder keeps its parent and its documents. */
export const documentFolderRenameRequestSchema = z.object({
  name: z.string(),
});

/** The new parent of a folder; null moves it to the root. */
export const documentFolderMoveRequestSchema = z.object({
  parentId: z.string().nullable(),
});

/** The folder to file a document in; null files it at the root. */
export const documentFolderAssignRequestSchema = z.object({
  folderId: z.string().nullable(),
});

// ── Form Schemas ────────────────────────────────────────────────────

/**
 * Builds the folder name form schema, for a new folder and a rename, with the
 * server's rules: required, at most 255 characters once trimmed, and no slash
 * or backslash. `t` is the `documents.folders.form` translator.
 */
export const createDocumentFolderFormSchema = (t: (key: string) => string) =>
  z.object({
    name: z
      .string()
      .trim()
      .min(1, t("errors.nameRequired"))
      .max(DOCUMENT_FOLDER_LIMITS.nameMax, t("errors.nameMax"))
      .regex(FOLDER_NAME_PATTERN, t("errors.nameSlash")),
  });

// ── Response Schemas ────────────────────────────────────────────────

/**
 * One folder of the organization. The list holds every folder, flat and
 * ordered by name; the tree is built from `parentId`, null at the root.
 * `documentCount` counts the documents filed directly in it.
 */
export const documentFolderSchema = z.object({
  id: z.string(),
  parentId: z.string().nullable(),
  name: z.string(),
  documentCount: z.number(),
  updatedBy: documentUserSchema,
  updatedAt: instantSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type DocumentFolderCreateRequest = z.infer<typeof documentFolderCreateRequestSchema>;
export type DocumentFolderRenameRequest = z.infer<typeof documentFolderRenameRequestSchema>;
export type DocumentFolderMoveRequest = z.infer<typeof documentFolderMoveRequestSchema>;
export type DocumentFolderAssignRequest = z.infer<typeof documentFolderAssignRequestSchema>;
export type DocumentFolderFormValues = z.infer<ReturnType<typeof createDocumentFolderFormSchema>>;
export type DocumentFolder = z.infer<typeof documentFolderSchema>;
