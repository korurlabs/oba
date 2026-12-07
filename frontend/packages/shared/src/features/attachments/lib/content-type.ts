/**
 * Content type rules shared by the attachment list and the attachment
 * preview, so both agree on what counts as an image.
 */

/** Image types every supported browser draws in an img element. */
const PREVIEWABLE_IMAGE_TYPES: ReadonlySet<string> = new Set([
  "image/png",
  "image/jpeg",
  "image/jpg",
  "image/gif",
  // Chat images are uploaded as WebP.
  "image/webp",
]);

/** The media type without parameters, lower case; empty when unknown. */
export function baseContentType(contentType: string | null | undefined): string {
  return (contentType ?? "").split(";")[0]?.trim().toLowerCase() ?? "";
}

/** True for any image type, e.g. to show a thumbnail instead of a file icon. */
export function isImageContentType(contentType: string | null | undefined): boolean {
  return baseContentType(contentType).startsWith("image/");
}

/** True for an image the preview draws inline: PNG, JPEG, GIF and WebP. */
export function isPreviewableImageType(contentType: string | null | undefined): boolean {
  return PREVIEWABLE_IMAGE_TYPES.has(baseContentType(contentType));
}

/** True for a PDF, which the preview shows in an iframe. */
export function isPdfContentType(contentType: string | null | undefined): boolean {
  return baseContentType(contentType) === "application/pdf";
}
