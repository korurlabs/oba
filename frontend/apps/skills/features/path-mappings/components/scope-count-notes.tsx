import { useTranslations } from "next-intl";

import { PATH_MAPPING_VERSIONS_MAX } from "../hooks/use-provider-comparison";

export type ScopeCountNotesProps = {
  scope: string | null;
  /** The number of versions the scope holds, to say why counts are missing above the limit. */
  versionCount: number;
  /** The whole sentence that asks for a scope, naming what it adds, such as "Choose a repository or pack to count its files." */
  chooseScope: string;
};

/** Why the counts or states are missing: no scope chosen, or more versions than Skills counts at once. */
export function ScopeCountNotes({ scope, versionCount, chooseScope }: ScopeCountNotesProps) {
  const t = useTranslations("pathMappings.notes");
  return (
    <>
      {scope === null && <p className="text-muted-foreground text-sm">{chooseScope}</p>}
      {versionCount > PATH_MAPPING_VERSIONS_MAX && (
        <p className="text-muted-foreground text-sm">
          {t("tooManyVersions", { max: PATH_MAPPING_VERSIONS_MAX })}
        </p>
      )}
    </>
  );
}
