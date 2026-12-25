"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, X } from "lucide-react";
import { Button } from "@oba/ui/sky/button";

interface ChatDirectHeaderProps {
  title: ReactNode;
  subtitle?: ReactNode;
  /** Shown before the title; null for the inbox, which has nowhere to go back to. */
  onBack?: () => void;
  /** Leading avatar or icon. */
  leading?: ReactNode;
  /** Buttons before the close button. */
  actions?: ReactNode;
  onClose: () => void;
}

/** The header of a direct conversation's page and of each view in the direct message dialog: back, title, the view's actions, close. */
export function ChatDirectHeader({ title, subtitle, onBack, leading, actions, onClose }: ChatDirectHeaderProps) {
  const t = useTranslations("chat.direct");
  return (
    <header className="text-chat-foreground relative flex h-[52px] shrink-0 items-center gap-2 px-2">
      {onBack && (
        <Button variant="ghost" size="icon-sm" onClick={onBack} aria-label={t("back")}>
          <ArrowLeft />
        </Button>
      )}
      {leading}
      <div className={onBack || leading ? "min-w-0 flex-1" : "min-w-0 flex-1 pl-2"}>
        <h2 className="truncate text-[14.5px] leading-5 font-semibold">{title}</h2>
        {subtitle && <p className="text-chat-muted truncate text-[11.5px]">{subtitle}</p>}
      </div>
      {actions}
      <Button variant="ghost" size="icon-sm" onClick={onClose} aria-label={t("close")}>
        <X />
      </Button>
      <span aria-hidden className="bg-chat-hairline absolute inset-x-0 bottom-0 h-px" />
    </header>
  );
}
