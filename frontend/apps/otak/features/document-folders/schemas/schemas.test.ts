import { describe, expect, test } from "bun:test";
import {
  createDocumentFolderFormSchema,
  documentFolderAssignRequestSchema,
  documentFolderCreateRequestSchema,
  documentFolderMoveRequestSchema,
  documentFolderSchema,
} from ".";

const t = (key: string): string => `t:${key}`;

const FOLDER = {
  id: "folder-1",
  parentId: null,
  name: "Proposals",
  documentCount: 3,
  updatedBy: { id: "user-1", displayName: "Merthan Tukus" },
  updatedAt: "2026-12-10T09:15:00Z",
};

describe("folder response", () => {
  test("a root folder parses", () => {
    expect(documentFolderSchema.safeParse(FOLDER).success).toBe(true);
  });

  test("a subfolder edited by a user who is gone parses", () => {
    const folder = {
      ...FOLDER,
      parentId: "folder-0",
      updatedBy: { id: "user-2", displayName: null },
    };
    expect(documentFolderSchema.safeParse(folder).success).toBe(true);
  });

  test("a folder without its document count is refused", () => {
    expect(documentFolderSchema.safeParse({ ...FOLDER, documentCount: undefined }).success).toBe(
      false
    );
  });
});

describe("folder requests", () => {
  test("a new folder at the root sends a null parent", () => {
    expect(documentFolderCreateRequestSchema.parse({ name: "Contracts", parentId: null })).toEqual({
      name: "Contracts",
      parentId: null,
    });
  });

  test("a move and a document filing take null for the root", () => {
    expect(documentFolderMoveRequestSchema.safeParse({ parentId: null }).success).toBe(true);
    expect(documentFolderAssignRequestSchema.safeParse({ folderId: null }).success).toBe(true);
  });
});

describe("folder name form", () => {
  const schema = createDocumentFolderFormSchema(t);

  function nameError(name: string): string | undefined {
    const result = schema.safeParse({ name });
    return result.success ? undefined : result.error.issues[0]?.message;
  }

  test("trims the name", () => {
    expect(schema.parse({ name: "  Proposals  " })).toEqual({ name: "Proposals" });
  });

  test("needs a name that is not only spaces", () => {
    expect(nameError("   ")).toBe("t:errors.nameRequired");
  });

  test("takes 100 characters and refuses 101", () => {
    expect(nameError("a".repeat(100))).toBeUndefined();
    expect(nameError("a".repeat(101))).toBe("t:errors.nameMax");
  });

  test.each(["2026/Q4", "2026\\Q4"])("refuses %s, as a name holds no slash", (name) => {
    expect(nameError(name)).toBe("t:errors.nameSlash");
  });
});
