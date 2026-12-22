import { afterEach, describe, expect, test } from "bun:test";
import { aruDocumentUrl, aruRelationDocumentsUrl } from "./aru-links";

const originalAruUrl = process.env.ARU_URL;

afterEach(() => {
  if (originalAruUrl === undefined) delete process.env.ARU_URL;
  else process.env.ARU_URL = originalAruUrl;
});

describe("Aru links", () => {
  test("point at the document pages of the configured Aru origin", () => {
    process.env.ARU_URL = "https://aru.example.test";
    expect(aruDocumentUrl("d 1")).toBe("https://aru.example.test/documents/d%201");
    expect(aruRelationDocumentsUrl("r-1")).toBe("https://aru.example.test/documents?relation=r-1");
  });
});
