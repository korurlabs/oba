import { compressImage, type CompressImageResult } from "@oba/shared/lib/compress-image";

/**
 * Whether a chat file is compressed before upload: every image the browser
 * can draw on a canvas. A GIF keeps its animation and an SVG is not a bitmap,
 * so both go as they are, like every file that is no image.
 */
export function shouldCompressChatImage(file: Pick<File, "type">): boolean {
  return file.type.startsWith("image/") && file.type !== "image/gif" && file.type !== "image/svg+xml";
}

/**
 * The files a message sends, with its images compressed to WebP at the width
 * and quality of ticket description images, so a 4 MB photo or screenshot
 * goes as a few hundred KB. Only the WebP is uploaded. An image is kept as it
 * is when compressing fails (a format the browser cannot decode, such as HEIC
 * in most browsers) or would make it larger (a small screenshot). The order
 * of the files is kept.
 */
export async function prepareChatFiles(
  files: readonly File[],
  compress: (file: File) => Promise<CompressImageResult> = compressImage,
): Promise<File[]> {
  return Promise.all(
    files.map(async (file) => {
      if (!shouldCompressChatImage(file)) return file;
      try {
        const { file: compressed } = await compress(file);
        return compressed.size < file.size ? compressed : file;
      } catch (error) {
        // The original still goes; only its size is lost, so this is logged, not shown.
        console.warn("[chat] image compression failed; sending the original", file.name, error);
        return file;
      }
    }),
  );
}
