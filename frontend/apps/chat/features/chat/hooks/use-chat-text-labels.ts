"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ChatTextLabels } from "../lib/chat-message-text";

/** The labels of one-line message texts; one object per language, so it is safe in dependency lists. */
export function useChatTextLabels(): ChatTextLabels {
  const t = useTranslations("chat.message");
  return useMemo(
    () => ({
      unknownMember: t("unknownMember"),
      unknownTicket: t("unknownTicket"),
      linkedItem: t("linkedItem"),
    }),
    [t]
  );
}
