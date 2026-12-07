import { describe, expect, test } from "bun:test";
import {
  baseContentType,
  isImageContentType,
  isPdfContentType,
  isPreviewableImageType,
} from "./content-type";

describe("baseContentType", () => {
  test("drops parameters and lower-cases", () => {
    expect(baseContentType("Image/WebP; charset=binary")).toBe("image/webp");
  });

  test("is empty when unknown", () => {
    expect(baseContentType(null)).toBe("");
    expect(baseContentType(undefined)).toBe("");
    expect(baseContentType("")).toBe("");
  });
});

describe("isPreviewableImageType", () => {
  test.each(["image/png", "image/jpeg", "image/jpg", "image/gif", "image/webp"])(
    "previews %s",
    (type) => {
      expect(isPreviewableImageType(type)).toBe(true);
    },
  );

  test("previews WebP whatever its case or parameters", () => {
    expect(isPreviewableImageType("IMAGE/WEBP")).toBe(true);
    expect(isPreviewableImageType("image/webp; q=0.9")).toBe(true);
  });

  test.each(["image/svg+xml", "image/tiff", "application/pdf", "text/plain", "", null, undefined])(
    "does not preview %p",
    (type) => {
      expect(isPreviewableImageType(type)).toBe(false);
    },
  );
});

describe("isImageContentType", () => {
  test("accepts every image type", () => {
    expect(isImageContentType("image/webp")).toBe(true);
    expect(isImageContentType("image/svg+xml")).toBe(true);
    expect(isImageContentType("Image/PNG")).toBe(true);
  });

  test("rejects other types", () => {
    expect(isImageContentType("application/pdf")).toBe(false);
    expect(isImageContentType(null)).toBe(false);
  });
});

describe("isPdfContentType", () => {
  test("accepts PDF with or without parameters", () => {
    expect(isPdfContentType("application/pdf")).toBe(true);
    expect(isPdfContentType("Application/PDF; name=a.pdf")).toBe(true);
  });

  test("rejects other types", () => {
    expect(isPdfContentType("image/webp")).toBe(false);
    expect(isPdfContentType(undefined)).toBe(false);
  });
});
