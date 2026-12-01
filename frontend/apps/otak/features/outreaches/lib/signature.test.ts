import { describe, expect, test } from "bun:test";
import type { DocumentTemplateListItem } from "@/features/document-templates/schemas";
import { signatureChoices, signatureTemplateQuery } from "./signature";

function template(overrides: Partial<DocumentTemplateListItem>): DocumentTemplateListItem {
  return {
    id: "signature-nl",
    name: "Handtekening",
    type: "SIGNATURE",
    language: "NL",
    legalEntityId: null,
    legalEntityShortName: null,
    ready: true,
    updatedAt: "2026-11-30T09:00:00Z",
    ...overrides,
  };
}

describe("signatureTemplateQuery", () => {
  test("asks the first 50 signatures in the mail's language", () => {
    expect(signatureTemplateQuery("TR")).toEqual({
      type: "SIGNATURE",
      language: "TR",
      page: 1,
      amount: 50,
    });
  });
});

describe("signatureChoices", () => {
  test("keeps only usable signatures in the mail's language, in order", () => {
    const rows = [
      template({ id: "a" }),
      template({ id: "english", language: "EN" }),
      template({ id: "no-html", ready: false }),
      template({ id: "proposal", type: "PROPOSAL" }),
      template({ id: "b" }),
    ];
    expect(signatureChoices(rows, "NL").map((row) => row.id)).toEqual(["a", "b"]);
  });

  test("the rows of the previous language are no choice while the new ones load", () => {
    expect(signatureChoices([template({ language: "NL" })], "EN")).toEqual([]);
  });
});
