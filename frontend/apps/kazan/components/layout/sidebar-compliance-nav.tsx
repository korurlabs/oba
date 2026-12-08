"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { ChevronRight, Gauge } from "lucide-react";
import { usePathname } from "@oba/shared/libs/i18n/navigation";
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from "@oba/ui/components/collapsible";
import {
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
} from "@oba/ui/sky/sidebar";
import { cn } from "@oba/ui/lib/utils";
import { COMPLIANCE_ROUTES } from "@/features/compliance/lib/compliance-routes";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { HoverPrefetchLink } from "./hover-prefetch-link";
import { useSidebarContext } from "./sidebar-context";
import { SIDEBAR_ROW_CLASS } from "./sidebar-item";

const COMPLIANCE_PATH = COMPLIANCE_ROUTES.score;

/**
 * The pages of the Compliance group, after the overview in the order of the
 * audit chain: asset, risk, requirement, policy, control, evidence. Each page has a
 * one-line hint, shown as its tooltip here and as its page's subtitle.
 */
const COMPLIANCE_CHILDREN = [
  {
    id: "score",
    href: COMPLIANCE_PATH,
    labelKey: "complianceScore",
    hintKey: "complianceScoreHint",
  },
  {
    id: "assets",
    href: COMPLIANCE_ROUTES.assets,
    labelKey: "complianceAssets",
    hintKey: "complianceAssetsHint",
  },
  {
    id: "risks",
    href: COMPLIANCE_ROUTES.risks,
    labelKey: "complianceRisks",
    hintKey: "complianceRisksHint",
  },
  {
    id: "requirements",
    href: COMPLIANCE_ROUTES.requirements,
    labelKey: "complianceRequirements",
    hintKey: "complianceRequirementsHint",
  },
  {
    id: "policies",
    href: COMPLIANCE_ROUTES.policies,
    labelKey: "compliancePolicies",
    hintKey: "compliancePoliciesHint",
  },
  {
    id: "controls",
    href: COMPLIANCE_ROUTES.controls,
    labelKey: "complianceControls",
    hintKey: "complianceControlsHint",
  },
  {
    id: "evidence",
    href: COMPLIANCE_ROUTES.evidence,
    labelKey: "complianceEvidence",
    hintKey: "complianceEvidenceHint",
  },
] as const;

/** True on `path` itself and on any route nested under it. */
function isOnPath(pathname: string, path: string): boolean {
  return pathname === path || pathname.startsWith(`${path}/`);
}

/**
 * True when `href` is the active child: the Compliance Score only on its own route, the
 * other pages on their route and anything under it.
 */
export function isComplianceChildActive(pathname: string, href: string): boolean {
  return href === COMPLIANCE_PATH ? pathname === COMPLIANCE_PATH : isOnPath(pathname, href);
}

/**
 * The "Compliance" group: a row that folds open and shut, with Compliance
 * Score, Assets, Risks, Requirements, Policies, Controls and Evidence under it, built
 * from the menu primitives as the Chats row is. It starts open on a compliance
 * route and closed elsewhere;
 * once the reader folds it, that choice holds for the visit. The active
 * child is highlighted, and so is the row while it is folded over the
 * active page. The collapsed rail hides the children, so there the row is a
 * link to the Compliance Score instead of a toggle.
 */
export function ComplianceNavItem() {
  const t = useTranslations("sidebar");
  const pathname = usePathname();
  const { closeMobile } = useSidebarContext();
  const isUnderCompliance = isOnPath(pathname, COMPLIANCE_PATH);
  const [toggled, setToggled] = useState<boolean | null>(null);
  const open = toggled ?? isUnderCompliance;
  const label = t("compliance");

  return (
    <Collapsible asChild open={open} onOpenChange={setToggled}>
      <SidebarMenuItem>
        <CollapsibleTrigger asChild>
          <SidebarMenuButton
            isActive={isUnderCompliance && !open}
            className={cn(SIDEBAR_ROW_CLASS, "group-data-[collapsible=icon]:hidden")}
          >
            <Gauge />
            <span>{label}</span>
            <ChevronRight
              aria-hidden
              className={cn("ml-auto transition-transform", open && "rotate-90")}
            />
          </SidebarMenuButton>
        </CollapsibleTrigger>
        <SidebarMenuButton
          asChild
          isActive={isUnderCompliance}
          tooltip={label}
          className={cn(SIDEBAR_ROW_CLASS, "hidden group-data-[collapsible=icon]:flex")}
        >
          <HoverPrefetchLink href={COMPLIANCE_PATH} onClick={closeMobile}>
            <Gauge />
            <span>{label}</span>
          </HoverPrefetchLink>
        </SidebarMenuButton>
        <CollapsibleContent>
          <SidebarMenuSub aria-label={label} className="mr-px pr-0">
            {COMPLIANCE_CHILDREN.map((child) => (
              <SidebarMenuSubItem key={child.id}>
                <Tooltip>
                  <TooltipTrigger asChild>
                    <SidebarMenuSubButton
                      asChild
                      isActive={isComplianceChildActive(pathname, child.href)}
                    >
                      <HoverPrefetchLink href={child.href} onClick={closeMobile}>
                        <span>{t(child.labelKey)}</span>
                      </HoverPrefetchLink>
                    </SidebarMenuSubButton>
                  </TooltipTrigger>
                  <TooltipContent side="right">{t(child.hintKey)}</TooltipContent>
                </Tooltip>
              </SidebarMenuSubItem>
            ))}
          </SidebarMenuSub>
        </CollapsibleContent>
      </SidebarMenuItem>
    </Collapsible>
  );
}
