import type { Owner } from "../schemas";
import type { ScopeTranslator } from "./scope-source";

/** "Pack village": every page puts the word before a pack's name, so it never reads as a repository. */
export function ownerLabel(t: ScopeTranslator, owner: Pick<Owner, "name">): string {
  return t("source.packLabel", { name: owner.name });
}
