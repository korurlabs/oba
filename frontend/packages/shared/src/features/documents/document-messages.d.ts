/*
 * The `documents` and `documentTemplates` messages the shared document and
 * template features read. They live in the locale files of each app that
 * shows documents (Drive and Otak), whose own pages use the same namespaces, and
 * an app's compile checks every key against that file. No app includes this
 * file: it stands in for those namespaces only when the shared package is
 * type-checked on its own, where no app locale exists.
 */

declare global {
  interface AppSpecificMessages {
    documents: Record<string, string>;
    documentTemplates: Record<string, string>;
  }
}

export {};
