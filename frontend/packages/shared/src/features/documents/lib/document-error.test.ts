import { describe, expect, test } from "bun:test";
import { ApiError } from "../../../api/axios";
import { documentErrorText, documentFieldErrors } from "./document-error";

const t = (key: string): string => `t:${key}`;

function apiError(code: string | undefined, errorValues: Record<string, unknown> = {}): ApiError {
  return new ApiError("server message", { status: 422, code, errorValues });
}

describe("documentErrorText", () => {
  test.each([
    ["DOC_NOT_002", "t:errors.notFound"],
    ["DOC_NOT_001", "t:errors.templateNotFound"],
    ["DOC_NOT_003", "t:errors.folderNotFound"],
    ["DOC_STA_003", "t:errors.folderNameTaken"],
    ["DOC_STA_004", "t:errors.folderNotEmpty"],
    ["DOC_VAL_006", "t:errors.folderIntoOwnSubtree"],
    ["DOC_VAL_001", "t:errors.fileNotHtmlOrPdf"],
    ["DOC_VAL_002", "t:errors.templateOfOtherLegalEntity"],
    ["DOC_VAL_008", "t:editor.notEditable"],
    ["DOC_STA_005", "t:editor.notConfigured"],
    ["LGE_NOT_001", "t:errors.legalEntityNotFound"],
    ["OTK_NOT_001", "t:errors.relationNotFound"],
    ["AZR_UPS_001", "t:errors.uploadFailed"],
    ["GEN_API_008", "t:errors.fileTooLarge"],
    ["APP_SEC_002", "t:errors.forbidden"],
    ["ORG_SEC_003", "t:errors.forbidden"],
    ["GEN_VAL_001", "t:errors.validation"],
  ])("%s shows its translated text", (code, text) => {
    expect(documentErrorText(apiError(code), t, "toast.saveError")).toBe(text);
  });

  test.each([
    ["DRIVE", "t:errors.noDriveAccess"],
    ["OTAK", "t:errors.noOtakAccess"],
  ])("APP_SEC_001 for %s names the missing app", (app, text) => {
    expect(documentErrorText(apiError("APP_SEC_001", { App: app }), t, "toast.saveError")).toBe(
      text
    );
  });

  test("APP_SEC_001 without an app falls back to the Drive text", () => {
    expect(documentErrorText(apiError("APP_SEC_001"), t, "toast.saveError")).toBe(
      "t:errors.noDriveAccess"
    );
  });

  test("an unmapped code shows the server's message", () => {
    expect(documentErrorText(apiError("DOC_XXX_999"), t, "toast.saveError")).toBe("server message");
  });

  test("an error without a message falls back to the fallback key", () => {
    expect(documentErrorText(new Error(""), t, "toast.saveError")).toBe("t:toast.saveError");
  });
});

describe("documentFieldErrors", () => {
  test("a legal entity that is gone is shown on the legal entity field", () => {
    expect(documentFieldErrors(apiError("LGE_NOT_001"), t)).toEqual({
      legalEntityId: "t:errors.legalEntityNotFound",
    });
  });

  test("a template of another legal entity is shown on the template field", () => {
    expect(documentFieldErrors(apiError("DOC_VAL_002"), t)).toEqual({
      templateId: "t:errors.templateOfOtherLegalEntity",
    });
  });

  test("a template that is gone is shown on the template field", () => {
    expect(documentFieldErrors(apiError("DOC_NOT_001"), t)).toEqual({
      templateId: "t:errors.templateNotFound",
    });
  });

  test("a relation that is gone is shown on the relation field", () => {
    expect(documentFieldErrors(apiError("OTK_NOT_001"), t)).toEqual({
      relationId: "t:errors.relationNotFound",
    });
  });

  test("a folder name a sibling has is shown on the name field", () => {
    expect(documentFieldErrors(apiError("DOC_STA_003"), t)).toEqual({
      name: "t:errors.folderNameTaken",
    });
  });

  test("a parent inside the folder's own subtree is shown on the parent field", () => {
    expect(documentFieldErrors(apiError("DOC_VAL_006"), t)).toEqual({
      parentId: "t:errors.folderIntoOwnSubtree",
    });
  });

  test("a folder that is gone names no field", () => {
    expect(documentFieldErrors(apiError("DOC_NOT_003"), t)).toEqual({});
  });

  test("a refused file part is shown on its file field", () => {
    expect(documentFieldErrors(apiError("DOC_VAL_001", { pdf: "not a PDF" }), t)).toEqual({
      pdfFile: "t:errors.fileNotHtmlOrPdf",
    });
  });

  test("a 422 names its fields, the owner as the relation", () => {
    expect(
      documentFieldErrors(
        apiError("GEN_VAL_001", { title: "must not be blank", entityId: "must not be null" }),
        t
      )
    ).toEqual({ title: "must not be blank", relationId: "must not be null" });
  });

  test("another refusal names no field", () => {
    expect(documentFieldErrors(apiError("DOC_NOT_002"), t)).toEqual({});
  });
});
