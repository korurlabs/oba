"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import {
  BookOpen,
  DatabaseBackup,
  GitPullRequest,
  House,
  LifeBuoy,
  Newspaper,
  ShieldAlert,
  Siren,
  Ticket,
} from "lucide-react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useChatChannelListRealtime } from "@/features/chat/hooks/use-chat-realtime";
import { ChatChannelPurpose } from "@/features/chat/schemas";
import { isBackupsClosed } from "@/features/backups/lib/backup-access";
import { isComplianceClosed } from "@/features/compliance/lib/compliance-access";
import { isDisasterDrillsClosed } from "@/features/disaster-drills/lib/disaster-drill-access";
import { isPlaybooksClosed } from "@/features/playbooks/lib/playbook-access";
import { PLAYBOOKS_PATH } from "@/features/playbooks/lib/playbook-routes";
import { isVulnerabilitiesClosed } from "@/features/vulnerabilities/lib/vulnerability-access";
import { BoardsNavItem } from "./sidebar-boards-nav";
import { ChatChannelNavItem, ChatNavItem } from "./sidebar-chat-nav";
import { ComplianceNavItem } from "./sidebar-compliance-nav";
import { SidebarItem } from "./sidebar-item";

/** One row of Kazan's navigation, rendered inside a `SidebarMenu`. */
export interface KazanNavRow {
  id: string;
  node: ReactNode;
}

export interface KazanNavGroups {
  /** The security operations pages. */
  operations: KazanNavRow[];
  /** The tickets and the team's conversations. */
  work: KazanNavRow[];
}

/**
 * The rows of Kazan's navigation, in the two labelled sections of the menu. The
 * Vulnerabilities, Playbooks, Backup Runs and Compliance rows are left out for a
 * guest of the organization, whom the API refuses all four, and so is Disaster
 * Drills, whose drills name the systems to recover; Playbooks follows
 * Disaster Drills, whose drills run them. Each channel row shows only once its channel
 * exists. The chat rows follow channel changes on every page, not only in
 * the chat view.
 */
export function useKazanNavGroups(): KazanNavGroups {
  const t = useTranslations("sidebar");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const currentUserId = me?.id;
  const complianceClosed = isComplianceClosed(me, me?.defaultOrganizationId);
  const vulnerabilitiesClosed = isVulnerabilitiesClosed(me, me?.defaultOrganizationId);
  const backupsClosed = isBackupsClosed(me, me?.defaultOrganizationId);
  const playbooksClosed = isPlaybooksClosed(me, me?.defaultOrganizationId);
  const disasterDrillsClosed = isDisasterDrillsClosed(me, me?.defaultOrganizationId);
  useChatChannelListRealtime();

  const operations: KazanNavRow[] = [
    { id: "home", node: <SidebarItem href="/home" label={t("home")} icon={House} /> },
    {
      id: "incidents",
      node: <SidebarItem href="/incidents" label={t("incidents")} icon={Siren} />,
    },
    ...(vulnerabilitiesClosed
      ? []
      : [
          {
            id: "vulnerabilities",
            node: (
              <SidebarItem
                href="/vulnerabilities"
                label={t("vulnerabilities")}
                icon={ShieldAlert}
              />
            ),
          },
        ]),
    ...(disasterDrillsClosed
      ? []
      : [
          {
            id: "disasterDrills",
            node: (
              <SidebarItem href="/disaster-drills" label={t("disasterDrills")} icon={LifeBuoy} />
            ),
          },
        ]),
    ...(playbooksClosed
      ? []
      : [
          {
            id: "playbooks",
            node: <SidebarItem href={PLAYBOOKS_PATH} label={t("playbooks")} icon={BookOpen} />,
          },
        ]),
    ...(backupsClosed
      ? []
      : [
          {
            id: "backupRuns",
            node: <SidebarItem href="/backup-runs" label={t("backupRuns")} icon={DatabaseBackup} />,
          },
        ]),
  ];
  if (!complianceClosed) {
    operations.push({
      id: "compliance",
      node: <ComplianceNavItem />,
    });
  }

  const work: KazanNavRow[] = [
    {
      id: "tickets",
      node: (
        <SidebarItem
          href={`/tickets?assigneeIds=${currentUserId}`}
          label={t("tickets")}
          icon={Ticket}
        />
      ),
    },
    {
      id: "dailyUpdates",
      node: (
        <ChatChannelNavItem
          purpose={ChatChannelPurpose.DAILY_UPDATES}
          label={t("dailyUpdates")}
          icon={Newspaper}
        />
      ),
    },
    {
      id: "pullRequests",
      node: (
        <ChatChannelNavItem
          purpose={ChatChannelPurpose.PULL_REQUESTS}
          label={t("pullRequests")}
          icon={GitPullRequest}
        />
      ),
    },
    { id: "chats", node: <ChatNavItem /> },
    { id: "boards", node: <BoardsNavItem /> },
  ];

  return { operations, work };
}
