"use client";

import { useRef, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Upload } from "lucide-react";
import { cn } from "@/lib/utils";
import { isFileDrag } from "../lib/upload-queue";

export interface DocumentDropZoneProps {
  /** Off while a batch is on its way or when there is no folder to upload into. */
  disabled: boolean;
  /** Where the files go, named in the hint while files hover over the list. */
  targetName: string;
  onFiles: (files: File[]) => void;
  children: ReactNode;
}

/**
 * The library list as a place to drop files from the desktop, as a file
 * library takes them. Only a drag that carries files counts; any other drag
 * passes through untouched.
 */
export function DocumentDropZone({
  disabled,
  targetName,
  onFiles,
  children,
}: DocumentDropZoneProps) {
  const t = useTranslations("documents");
  const [active, setActive] = useState(false);
  // Entering a child fires enter on it before leave on the parent, so a
  // counter, not a flag, tells when the drag has really left the zone.
  const depth = useRef(0);

  // A file dropped where the page does not take it would make the browser
  // open it in place of the page, cutting off an upload on its way. While
  // the zone is off, a file drag is therefore still caught, only refused.
  return (
    <div
      className="@container relative flex min-h-full flex-col gap-3.5 p-4 sm:px-6 sm:pb-6"
      onDragEnter={(event) => {
        if (!isFileDrag(event.dataTransfer)) return;
        event.preventDefault();
        depth.current += 1;
        if (!disabled) setActive(true);
      }}
      onDragOver={(event) => {
        if (!isFileDrag(event.dataTransfer)) return;
        event.preventDefault();
        event.dataTransfer.dropEffect = disabled ? "none" : "copy";
      }}
      onDragLeave={(event) => {
        if (!isFileDrag(event.dataTransfer)) return;
        depth.current = Math.max(0, depth.current - 1);
        if (depth.current === 0) setActive(false);
      }}
      onDrop={(event) => {
        if (!isFileDrag(event.dataTransfer)) return;
        event.preventDefault();
        depth.current = 0;
        setActive(false);
        if (!disabled) onFiles(Array.from(event.dataTransfer.files));
      }}
    >
      {children}
      {active && (
        <div
          className={cn(
            "border-primary bg-primary/5 pointer-events-none absolute inset-2 z-10",
            "flex items-center justify-center rounded-lg border-2 border-dashed"
          )}
        >
          <p className="bg-card text-primary flex items-center gap-2 rounded-md px-3 py-2 text-sm font-medium shadow-sm">
            <Upload className="size-4" aria-hidden="true" />
            {t("upload.dropHint", { name: targetName })}
          </p>
        </div>
      )}
    </div>
  );
}
