import { DOCUMENT_LIMITS } from "@oba/shared/features/documents/schemas";

/**
 * Where one file of an upload stands: waiting its turn, on its way with the
 * share of bytes sent, stored, refused before sending as larger than the
 * server takes, or refused by the server with its error.
 */
export type UploadState =
  | { status: "waiting" }
  | { status: "uploading"; progress: number }
  | { status: "done" }
  | { status: "tooLarge" }
  | { status: "failed"; error: unknown };

/** Sends one file; `onProgress` gets the share of bytes sent, from 0 to 1. */
export type UploadFile = (file: File, onProgress: (fraction: number) => void) => Promise<unknown>;

/** The state every file starts in: a file over the limit is refused at once, the rest wait. */
export function initialUploadStates(
  files: readonly File[],
  maxBytes: number = DOCUMENT_LIMITS.libraryFileMaxBytes
): UploadState[] {
  return files.map((file) =>
    file.size > maxBytes ? { status: "tooLarge" } : { status: "waiting" }
  );
}

/**
 * Uploads the files one after another, so a large batch does not compete
 * for the connection and each file shows its own progress. A file over the
 * server's limit is never sent, as the server would read it whole only to
 * refuse it. A refused file does not stop the others. `onUpdate` gets every
 * change of a file's state by its index; the final states come back.
 */
export async function runUploadQueue(
  files: readonly File[],
  upload: UploadFile,
  onUpdate: (index: number, state: UploadState) => void,
  maxBytes: number = DOCUMENT_LIMITS.libraryFileMaxBytes
): Promise<UploadState[]> {
  const states = initialUploadStates(files, maxBytes);
  states.forEach((state, index) => onUpdate(index, state));
  for (const [index, file] of files.entries()) {
    if (states[index]?.status !== "waiting") continue;
    const set = (state: UploadState) => {
      states[index] = state;
      onUpdate(index, state);
    };
    set({ status: "uploading", progress: 0 });
    try {
      await upload(file, (progress) => set({ status: "uploading", progress }));
      set({ status: "done" });
    } catch (error) {
      // The caller shows the refusal per file; the batch goes on with the next one.
      set({ status: "failed", error });
    }
  }
  return states;
}

/**
 * Whether a drag carries files from the desktop. A row dragged inside the
 * page carries none, so only a desktop drag may start an upload.
 */
export function isFileDrag(dataTransfer: Pick<DataTransfer, "types"> | null): boolean {
  return dataTransfer !== null && Array.from(dataTransfer.types).includes("Files");
}
