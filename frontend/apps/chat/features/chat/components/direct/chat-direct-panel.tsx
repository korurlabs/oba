"use client";

import { useEffect } from "react";
import { useTranslations } from "next-intl";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Dialog, DialogContent, DialogTitle } from "@oba/ui/sky/dialog";
import { useSidebar } from "@oba/ui/sky/sidebar";
import { chatDirectPanel, useChatDirectPanel } from "../../lib/chat-direct-panel";
import { chatDirectPath } from "../../lib/chat-space";
import { ChatDirectGroupInfo } from "./chat-direct-group-info";
import { ChatDirectInbox } from "./chat-direct-inbox";
import { ChatDirectPeoplePicker } from "./chat-direct-people-picker";

/**
 * What the direct messages need besides their list in the menu and their
 * pages: the search over people and messages, a new message, and a group's
 * info and people, one view at a time in a dialog. Asked to show a
 * conversation, it opens that conversation's page.
 */
export function ChatDirectPanel() {
  const t = useTranslations("chat.direct");
  const router = useRouter();
  const { setOpenMobile } = useSidebar();
  const { open, view, opener } = useChatDirectPanel();
  const target = open && view.kind === "conversation" ? view : null;

  useEffect(() => {
    if (!target) return;
    const jump = target.messageId ? `?jump=${encodeURIComponent(target.messageId)}` : "";
    chatDirectPanel.close();
    setOpenMobile(false);
    router.push(`${chatDirectPath(target.id)}${jump}`);
  }, [target, router, setOpenMobile]);

  const close = chatDirectPanel.close;
  return (
    <Dialog open={open && !target} onOpenChange={(next) => !next && close()}>
      <DialogContent
        showCloseButton={false}
        aria-describedby={undefined}
        // The search field takes the focus here and not with autoFocus: the
        // dialog then returns it to the field when the menu that opened the
        // dialog closes and takes the focus back to its button.
        onOpenAutoFocus={(event) => {
          const field = event.currentTarget instanceof HTMLElement && event.currentTarget.querySelector("input");
          if (!field) return;
          event.preventDefault();
          field.focus();
        }}
        // The dialog has no trigger of its own that would take the focus back.
        onCloseAutoFocus={(event) => {
          if (!opener?.isConnected) return;
          event.preventDefault();
          opener.focus();
        }}
        className="flex h-[580px] max-h-[calc(100svh-2rem)] flex-col gap-0 overflow-hidden p-0 sm:max-w-md"
      >
        <DialogTitle className="sr-only">{t("panelLabel")}</DialogTitle>
        {view.kind === "inbox" && <ChatDirectInbox onClose={close} />}
        {view.kind === "new" && <ChatDirectPeoplePicker mode={{ kind: "new" }} onClose={close} />}
        {view.kind === "add" && <ChatDirectPeoplePicker mode={{ kind: "add", channelId: view.id }} onClose={close} />}
        {view.kind === "info" && <ChatDirectGroupInfo key={view.id} channelId={view.id} onClose={close} />}
      </DialogContent>
    </Dialog>
  );
}
