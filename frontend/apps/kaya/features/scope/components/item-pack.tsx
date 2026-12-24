"use client";

import { useTranslations } from "next-intl";

import { PackLink } from "@/components/common";

import type { Owner } from "../schemas";
import { ownerById } from "./owners";
import type { Scope } from "./scope-data";

export type ItemPackProps = {
  /** The pack that delivers the item. */
  ownerId: string;
  scope: Scope;
  owners: readonly Owner[];
  className?: string;
};

/**
 * The pack an item of a config list comes from, linked to that pack, so an
 * admin can open the source of any rule, skill, convention or guardrail. On
 * a pack's own list its own items say "This pack": a link back to the page
 * being read would tell nothing.
 */
export function ItemPack({ ownerId, scope, owners, className }: ItemPackProps) {
  const t = useTranslations("scope.itemPack");
  if (scope.kind === "PACK" && ownerId === scope.packId) {
    return <span className="text-muted-foreground">{t("thisPack")}</span>;
  }
  return (
    <PackLink packId={ownerId} name={ownerById(owners, ownerId)?.name} className={className} />
  );
}
