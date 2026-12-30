import { Fragment } from "react";
import { useTranslations } from "next-intl";

import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { PackLink, RepositoryLink } from "@/components/common";
import type { Owner } from "@/features/scope/schemas";
import type { RepositoryResponse } from "@/features/sessions/schemas";
import { humanize } from "@/lib/claude-plan";

import type { Violation } from "../schemas";

export type ViolationsProps = {
  violations: readonly Violation[];
  /** The heading; by default it says the change breaks the rules. */
  title?: string;
  /**
   * Every pack and repository, to name the ones a rule points at. A caller
   * that passes none, or whose lists still load, shows the rules without them
   * rather than with "Unknown" names.
   */
  owners?: readonly Owner[];
  repositories?: readonly RepositoryResponse[];
};

/**
 * The rules a change breaks as a submit or an approval would check them now.
 * A rule can break in one repository's composition or between packs, so the
 * repository and packs it names are shown as links: the reviewer has to know
 * where to look before the change can go through.
 */
export function Violations({ violations, title, owners, repositories }: ViolationsProps) {
  const t = useTranslations("changes");
  const packName = (packId: string) => owners?.find((owner: Owner) => owner.id === packId)?.name;
  const repositoryName = (repositoryId: string) =>
    repositories?.find((repository: RepositoryResponse) => repository.id === repositoryId)?.name;
  return (
    <Card role="alert" className="border-error/40 bg-error-light gap-3">
      <CardHeader>
        <CardTitle className="text-base">
          {title ?? t("violationsTitle", { count: violations.length })}
        </CardTitle>
      </CardHeader>
      <CardContent>
        <ul className="flex flex-col gap-2 text-sm">
          {violations.map((violation: Violation, index: number) => {
            const packIds = owners === undefined ? [] : (violation.ownerIds ?? []);
            const repositoryId = repositories === undefined ? null : violation.repositoryId;
            return (
              <li
                key={`${violation.path ?? ""}:${violation.rule}:${index}`}
                className="break-words"
              >
                {violation.path && <code className="font-mono">{violation.path}</code>}
                {violation.path && ": "}
                {violation.message ?? humanize(violation.rule.toLowerCase())}
                {(repositoryId || packIds.length > 0) && (
                  <div className="text-muted-foreground flex flex-wrap gap-x-4 text-xs">
                    {repositoryId && (
                      <span>
                        {t("violation.repository")}{" "}
                        <RepositoryLink
                          repositoryId={repositoryId}
                          name={repositoryName(repositoryId)}
                        />
                      </span>
                    )}
                    {packIds.length > 0 && (
                      <span>
                        {t("violation.packs", { count: packIds.length })}{" "}
                        {packIds.map((packId: string, position: number) => (
                          <Fragment key={packId}>
                            {position > 0 && ", "}
                            <PackLink packId={packId} name={packName(packId)} />
                          </Fragment>
                        ))}
                      </span>
                    )}
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      </CardContent>
    </Card>
  );
}
