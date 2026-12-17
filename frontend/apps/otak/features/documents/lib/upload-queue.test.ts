import { describe, expect, test } from "bun:test";
import { isFileDrag, runUploadQueue, type UploadFile, type UploadState } from "./upload-queue";

const MAX = 100;

function file(name: string, size: number): File {
  return new File([new Uint8Array(size)], name);
}

/** Records every file sent and every state change, and refuses the names in `refuse`. */
function harness(refuse: string[] = []) {
  const sent: string[] = [];
  const updates: [number, UploadState["status"]][] = [];
  const upload: UploadFile = (sending, onProgress) => {
    sent.push(sending.name);
    onProgress(0.5);
    if (refuse.includes(sending.name)) return Promise.reject(new Error(`refused ${sending.name}`));
    onProgress(1);
    return Promise.resolve();
  };
  const onUpdate = (index: number, state: UploadState) => updates.push([index, state.status]);
  return { sent, updates, upload, onUpdate };
}

describe("runUploadQueue", () => {
  test("uploads every file one after another and reports each as done", async () => {
    const h = harness();
    const files = [file("a.pdf", 10), file("b.docx", 20)];
    const states = await runUploadQueue(files, h.upload, h.onUpdate, MAX);

    expect(h.sent).toEqual(["a.pdf", "b.docx"]);
    expect(states.map((state) => state.status)).toEqual(["done", "done"]);
    // The first file is through before the second starts.
    const firstDone = h.updates.findIndex(([i, s]) => i === 0 && s === "done");
    const secondStart = h.updates.findIndex(([i, s]) => i === 1 && s === "uploading");
    expect(firstDone).toBeLessThan(secondStart);
  });

  test("reports the progress of the file on its way", async () => {
    const progress: number[] = [];
    await runUploadQueue(
      [file("a.pdf", 10)],
      (_, onProgress) => {
        onProgress(0.25);
        onProgress(1);
        return Promise.resolve();
      },
      (_, state) => {
        if (state.status === "uploading") progress.push(state.progress);
      },
      MAX
    );
    expect(progress).toEqual([0, 0.25, 1]);
  });

  test("a refused file is marked failed with its error and the others still go", async () => {
    const h = harness(["b.docx"]);
    const files = [file("a.pdf", 10), file("b.docx", 20), file("c.xlsx", 30)];
    const states = await runUploadQueue(files, h.upload, h.onUpdate, MAX);

    expect(h.sent).toEqual(["a.pdf", "b.docx", "c.xlsx"]);
    expect(states.map((state) => state.status)).toEqual(["done", "failed", "done"]);
    const failed = states[1];
    expect(failed?.status === "failed" && (failed.error as Error).message).toBe("refused b.docx");
  });

  test("a file over the limit is refused before sending and the others still go", async () => {
    const h = harness();
    const files = [file("huge.zip", MAX + 1), file("a.pdf", MAX)];
    const states = await runUploadQueue(files, h.upload, h.onUpdate, MAX);

    expect(h.sent).toEqual(["a.pdf"]);
    expect(states.map((state) => state.status)).toEqual(["tooLarge", "done"]);
    // Refused up front, before the first file is sent.
    expect(h.updates[0]).toEqual([0, "tooLarge"]);
  });

  test("the default limit is the server's 250 MiB", async () => {
    const h = harness();
    const huge = { name: "huge.iso", size: 250 * 1024 * 1024 + 1 } as File;
    const states = await runUploadQueue([huge], h.upload, h.onUpdate);
    expect(h.sent).toEqual([]);
    expect(states[0]?.status).toBe("tooLarge");
  });
});

describe("isFileDrag", () => {
  test("a drag from the desktop carries files", () => {
    expect(isFileDrag({ types: ["Files"] })).toBe(true);
  });

  test("a drag of text or a link carries none", () => {
    expect(isFileDrag({ types: ["text/plain", "text/uri-list"] })).toBe(false);
    expect(isFileDrag(null)).toBe(false);
  });
});
