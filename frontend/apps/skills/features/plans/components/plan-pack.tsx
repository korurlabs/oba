import Link from "next/link";
import { useTranslations } from "next-intl";

import type { PlanReferenceResponse } from "../schemas";
import { packHref, referenceName } from "./plan-data";

/**
 * A plan's pack, linked to its page; "None" when no pack matched, with the
 * reason on a spec, whose folder names the pack: Skills matches the folder after
 * docs/claude/plans/ to a pack by name.
 */
export function PlanPack({
  pack,
  spec,
}: {
  pack: PlanReferenceResponse | null | undefined;
  spec: boolean;
}) {
  const t = useTranslations("plans.pack");
  if (!pack) {
    return (
      <span className="text-muted-foreground" title={spec ? t("noPackTitle") : undefined}>
        {t("none")}
      </span>
    );
  }
  return (
    <Link href={packHref(pack)} className="hover:underline">
      {referenceName(pack)}
    </Link>
  );
}
