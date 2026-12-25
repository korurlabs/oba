import { createLoader, createSerializer, parseAsString } from "nuqs/server";

/** What the page of a new document starts from: a template, the folder it goes into and its relation. */
export const documentCreateParams = {
  template: parseAsString,
  folder: parseAsString,
  relation: parseAsString,
};

export const loadDocumentCreateParams = createLoader(documentCreateParams);

/** The page that makes a new document, with what is already known about it. */
export const documentCreateHref = createSerializer(documentCreateParams).bind(
  null,
  "/documents/new"
);

/** The templates to start a document from, which keep what is already known about it. */
export const templateChoiceHref = createSerializer({
  folder: documentCreateParams.folder,
  relation: documentCreateParams.relation,
}).bind(null, "/templates");
