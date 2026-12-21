import { describe, expect, test } from "bun:test";
import type { DocumentTemplateListItem } from "@oba/shared/features/document-templates/schemas";
import { signatureChoices, signatureOptions, signatureTemplateQuery } from "./signature";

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

  test("lists the ready Turkish signatures under a Turkish mail, for every legal entity", () => {
    const rows = [
      template({ id: "tr-1", language: "TR" }),
      template({ id: "tr-2", language: "TR", legalEntityId: "entity-1" }),
      template({ id: "nl", language: "NL" }),
    ];
    expect(signatureChoices(rows, "TR").map((row) => row.id)).toEqual(["tr-1", "tr-2"]);
  });

  test("the rows of the previous language are no choice while the new ones load", () => {
    expect(signatureChoices([template({ language: "NL" })], "EN")).toEqual([]);
  });
});

describe("signatureOptions", () => {
  const rows = [
    template({ id: "a", name: "Kort" }),
    template({ id: "no-html", name: "Oud", ready: false }),
  ];

  test("lists the usable signatures by name", () => {
    expect(signatureOptions(rows, "NL", "", "Unavailable")).toEqual([
      { value: "a", label: "Kort" },
    ]);
  });

  test("keeps a selected signature that is no longer usable, by its name", () => {
    expect(signatureOptions(rows, "NL", "no-html", "Unavailable")).toEqual([
      { value: "a", label: "Kort" },
      { value: "no-html", label: "Oud" },
    ]);
  });

  test("labels a selected signature the list no longer holds as unavailable", () => {
    expect(signatureOptions(rows, "NL", "gone", "Unavailable")).toEqual([
      { value: "a", label: "Kort" },
      { value: "gone", label: "Unavailable" },
    ]);
  });
});
