"use client";

/** A compressed image and its intrinsic size after scaling. */
export interface CompressImageResult {
  file: File;
  width: number;
  height: number;
}

/** Widest an image is stored, in pixels; a wider one is scaled down. */
export const COMPRESS_IMAGE_MAX_WIDTH = 1200;

/** WebP quality of a compressed image. */
export const COMPRESS_IMAGE_QUALITY = 0.8;

/**
 * Compresses an image to WebP at the configured quality and a maximum
 * long-edge dimension. Returns the compressed file plus its intrinsic
 * dimensions captured from the canvas after scaling.
 *
 * Special cases:
 * - GIF: pass-through (no canvas conversion -- preserves animation).
 *   Dimensions are read from a transient <img> via URL.createObjectURL.
 * - SVG: rejected -- SVGs can carry stored XSS via embedded <script>;
 *   the caller must show the imageTypeBlocked toast and skip insertion.
 * - Non-image: rejected -- defensive guard for callers that forget to
 *   filter by MIME type before invoking.
 */
export async function compressImage(
  file: File,
  maxWidth = COMPRESS_IMAGE_MAX_WIDTH,
  quality = COMPRESS_IMAGE_QUALITY
): Promise<CompressImageResult> {
  if (!file.type.startsWith("image/")) {
    throw new Error("NOT_AN_IMAGE");
  }
  if (file.type === "image/svg+xml") {
    throw new Error("SVG_BLOCKED");
  }

  if (file.type === "image/gif") {
    // Read intrinsic dimensions without canvas-converting so animation is
    // preserved on upload.
    return new Promise<CompressImageResult>((resolve, reject) => {
      const objectUrl = URL.createObjectURL(file);
      const img = new window.Image();
      img.onload = () => {
        const width = img.naturalWidth;
        const height = img.naturalHeight;
        URL.revokeObjectURL(objectUrl);
        resolve({ file, width, height });
      };
      img.onerror = () => {
        URL.revokeObjectURL(objectUrl);
        reject(new Error("IMAGE_LOAD_FAILED"));
      };
      img.src = objectUrl;
    });
  }

  return new Promise<CompressImageResult>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = (e) => {
      const img = new window.Image();
      img.onload = () => {
        const canvas = document.createElement("canvas");
        let { width, height } = img;

        if (width > maxWidth) {
          height = (height * maxWidth) / width;
          width = maxWidth;
        }

        canvas.width = width;
        canvas.height = height;

        const ctx = canvas.getContext("2d");
        ctx?.drawImage(img, 0, 0, width, height);

        const outputType = "image/webp";
        const ext = ".webp";
        const baseName = file.name.replace(/\.[^/.]+$/, "");

        canvas.toBlob(
          (blob) => {
            if (blob) {
              resolve({
                file: new File([blob], baseName + ext, { type: outputType }),
                // Use the canvas's final dimensions, not the source's, since
                // we may have scaled to fit `maxWidth`.
                width: canvas.width,
                height: canvas.height,
              });
            } else {
              reject(new Error("CANVAS_TOBLOB_FAILED"));
            }
          },
          outputType,
          quality
        );
      };
      img.onerror = () => reject(new Error("IMAGE_LOAD_FAILED"));
      img.src = e.target?.result as string;
    };
    reader.onerror = () => reject(new Error("FILE_READ_FAILED"));
    reader.readAsDataURL(file);
  });
}
