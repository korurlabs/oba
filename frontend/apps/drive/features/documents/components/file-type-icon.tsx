import { createElement } from "react";
import { fileIconFor } from "../lib/document-file";

/** The icon of a stored file by its extension; decorative, as its name stands beside it. */
export function FileTypeIcon({
  fileName,
  className,
}: {
  fileName: string | null;
  className: string;
}) {
  return createElement(fileIconFor(fileName), { className, "aria-hidden": true });
}
