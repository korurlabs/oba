import { describe, expect, it } from "bun:test";
import { prepareChatFiles, shouldCompressChatImage } from "./chat-image-prep";

function file(name: string, type: string, size: number): File {
  return new File([new Uint8Array(size)], name, { type });
}

const toWebp = (size: number) => async (source: File) => ({
  file: file(source.name.replace(/\.[^.]+$/, ".webp"), "image/webp", size),
  width: 1200,
  height: 800,
});

describe("shouldCompressChatImage", () => {
  it("compresses drawable images and leaves GIF, SVG and other files alone", () => {
    expect(shouldCompressChatImage({ type: "image/png" })).toBe(true);
    expect(shouldCompressChatImage({ type: "image/jpeg" })).toBe(true);
    expect(shouldCompressChatImage({ type: "image/webp" })).toBe(true);
    expect(shouldCompressChatImage({ type: "image/gif" })).toBe(false);
    expect(shouldCompressChatImage({ type: "image/svg+xml" })).toBe(false);
    expect(shouldCompressChatImage({ type: "application/pdf" })).toBe(false);
  });
});

describe("prepareChatFiles", () => {
  it("sends only the WebP of a large image and keeps the other files and their order", async () => {
    const photo = file("photo.png", "image/png", 4_000_000);
    const pdf = file("spec.pdf", "application/pdf", 50_000);
    const gif = file("loop.gif", "image/gif", 900_000);

    const prepared = await prepareChatFiles([photo, pdf, gif], toWebp(200_000));

    expect(prepared.map((f) => [f.name, f.type, f.size])).toEqual([
      ["photo.webp", "image/webp", 200_000],
      ["spec.pdf", "application/pdf", 50_000],
      ["loop.gif", "image/gif", 900_000],
    ]);
  });

  it("keeps an image whose WebP would be larger", async () => {
    const tiny = file("dot.png", "image/png", 300);

    const prepared = await prepareChatFiles([tiny], toWebp(800));

    expect(prepared[0]).toBe(tiny);
  });

  it("keeps an image the browser cannot compress", async () => {
    const heic = file("phone.heic", "image/heic", 2_000_000);

    const prepared = await prepareChatFiles([heic], async () => {
      throw new Error("IMAGE_LOAD_FAILED");
    });

    expect(prepared[0]).toBe(heic);
  });
});
