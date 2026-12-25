import { afterEach, describe, expect, test } from "bun:test";
import { driveDocumentUrl, driveRelationDocumentsUrl } from "./drive-links";

const originalDriveUrl = process.env.DRIVE_URL;

afterEach(() => {
  if (originalDriveUrl === undefined) delete process.env.DRIVE_URL;
  else process.env.DRIVE_URL = originalDriveUrl;
});

describe("Drive links", () => {
  test("point at the document pages of the configured Drive origin", () => {
    process.env.DRIVE_URL = "https://drive.example.test";
    expect(driveDocumentUrl("d 1")).toBe("https://drive.example.test/documents/d%201");
    expect(driveRelationDocumentsUrl("r-1")).toBe("https://drive.example.test/documents?relation=r-1");
  });
});
