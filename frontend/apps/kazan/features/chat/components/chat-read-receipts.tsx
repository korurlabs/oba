"use client";

import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Check, CheckCheck, ChevronDown } from "lucide-react";
import {
  ContextMenuLabel,
  ContextMenuSeparator,
  ContextMenuSub,
  ContextMenuSubContent,
  ContextMenuSubTrigger,
} from "@oba/ui/components/context-menu";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import {
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
} from "@/components/ui/dropdown-menu";
import { getDisplayName } from "@/components/ui/user-avatar";
import { useChatReadReceipts } from "../hooks/use-chat-read-receipts";
import { useChatMeId, useChatMembers } from "../hooks/use-chat-messages";
import { chatMessageReceipt, type ChatMessageReceipt } from "../lib/chat-read-receipts";
import type { ChatMessageResponse, ChatReadReceiptResponse } from "../schemas";

interface ChatReadReceiptsContextValue {
  channelId: string;
  /** Null for the channel itself. */
  threadId: string | null;
  readers: readonly ChatReadReceiptResponse[] | undefined;
  meId: string | undefined;
  /** The display name of a reader; "unknown member" for someone the member list does not hold. */
  nameOf: (userId: string) => string;
}

const ChatReadReceiptsContext = createContext<ChatReadReceiptsContextValue | null>(null);

/**
 * Gives the messages of one conversation (the channel, or a thread) their read
 * receipts, from one request for the whole conversation that READ_RECEIPT
 * signals keep current. Only the ticks and the "Read by" menus read it, so a
 * moved reader re-renders those, never the messages themselves.
 */
export function ChatReadReceiptsProvider({
  channelId,
  threadId,
  children,
}: {
  channelId: string;
  threadId: string | null;
  children: ReactNode;
}) {
  const tMessage = useTranslations("chat.message");
  const meId = useChatMeId();
  const { data: receipts } = useChatReadReceipts(channelId, threadId);
  // The organization's members, already loaded for mentions; it names every reader.
  const { data: members } = useChatMembers();

  const unknownMember = tMessage("unknownMember");
  const names = useMemo(() => {
    const byId = new Map<string, string>();
    for (const member of members ?? []) {
      const name = getDisplayName({
        firstName: member.firstName ?? undefined,
        lastName: member.lastName ?? undefined,
        email: member.email ?? undefined,
      });
      if (name) byId.set(member.userId, name);
    }
    return byId;
  }, [members]);
  const nameOf = useCallback((userId: string) => names.get(userId) ?? unknownMember, [names, unknownMember]);

  const value = useMemo<ChatReadReceiptsContextValue>(
    () => ({ channelId, threadId, readers: receipts?.readers, meId, nameOf }),
    [channelId, threadId, receipts, meId, nameOf],
  );
  return <ChatReadReceiptsContext.Provider value={value}>{children}</ChatReadReceiptsContext.Provider>;
}

/**
 * The receipt of a message of the reader; null for anyone else's message, a
 * deleted placeholder, a message of another conversation than the provider's
 * or outside a provider (a thread's root above its panel), and while the
 * receipts load.
 */
export function useChatMessageReceipt(message: ChatMessageResponse): ChatMessageReceipt | null {
  const context = useContext(ChatReadReceiptsContext);
  const inConversation =
    !!context && message.channelId === context.channelId && (message.threadId ?? null) === context.threadId;
  const readers = inConversation ? context?.readers : undefined;
  const meId = context?.meId;
  const authorId = message.author?.userId;
  return useMemo(() => {
    if (!readers || !meId || message.deleted || authorId !== meId) return null;
    return chatMessageReceipt({ id: message.id, createdAt: message.createdAt, authorId }, readers);
  }, [readers, meId, authorId, message.deleted, message.id, message.createdAt]);
}

function useReaderName(): (userId: string) => string {
  const context = useContext(ChatReadReceiptsContext);
  const tMessage = useTranslations("chat.message");
  return context?.nameOf ?? (() => tMessage("unknownMember"));
}

/** The label of a receipt: "Sent", "Read by 2 of 5" or "Read by everyone". */
function useReceiptLabel(): (receipt: ChatMessageReceipt) => string {
  const t = useTranslations("chat.receipts");
  return useCallback(
    (receipt: ChatMessageReceipt) =>
      receipt.state === "sent"
        ? t("sent")
        : receipt.state === "readByAll"
          ? t("readByAll")
          : t("readBy", { read: receipt.readIds.length, total: receipt.total }),
    [t],
  );
}

// ── Tick ────────────────────────────────────────────────────────────

/**
 * WhatsApp's ticks next to the reader's own message: one grey tick once sent,
 * two grey ticks once some readers have read it, two primary-coloured ticks
 * once all of them have. Its label says the same in words, for the tooltip
 * and screen readers. Nothing for anyone else's message.
 */
export function ChatReadReceiptMark({ message }: { message: ChatMessageResponse }) {
  const receipt = useChatMessageReceipt(message);
  const label = useReceiptLabel();
  if (!receipt) return null;
  const Icon = receipt.state === "sent" ? Check : CheckCheck;
  const text = label(receipt);
  return (
    <span
      role="img"
      aria-label={text}
      title={text}
      data-receipt={receipt.state}
      className="inline-flex shrink-0 items-center"
    >
      {/* The colour sits on the icon itself: a message's header colours its icons muted. */}
      <Icon
        className={cn(
          "h-3.5 w-3.5",
          receipt.state === "readByAll" ? "text-primary!" : "text-muted-foreground",
        )}
        aria-hidden
      />
    </span>
  );
}

// ── "Read by" in the menus ──────────────────────────────────────────

/** Whether a message's menus offer "Read by": the reader's own message with someone to read it. */
export function useChatReadByMenu(message: ChatMessageResponse): ChatMessageReceipt | null {
  const receipt = useChatMessageReceipt(message);
  return receipt && receipt.total > 0 ? receipt : null;
}

const SUB_CONTENT_CLASS = "max-h-72 w-56 overflow-y-auto";

/** "Read by X of Y ›" in the "…" menu, opening who has read the message and who has not. */
export function ChatReadByDropdownItem({ receipt }: { receipt: ChatMessageReceipt }) {
  const t = useTranslations("chat.receipts");
  const nameOf = useReaderName();
  return (
    <>
      <DropdownMenuSeparator />
      <DropdownMenuSub>
        <DropdownMenuSubTrigger>
          <CheckCheck className={cn(receipt.state === "readByAll" && "text-primary")} />
          {t("readBy", { read: receipt.readIds.length, total: receipt.total })}
        </DropdownMenuSubTrigger>
        <DropdownMenuSubContent className={SUB_CONTENT_CLASS}>
          <ReaderList
            receipt={receipt}
            nameOf={nameOf}
            heading={(text) => <DropdownMenuLabel className="text-muted-foreground text-xs">{text}</DropdownMenuLabel>}
            separator={<DropdownMenuSeparator />}
            readHeading={t("readHeading")}
            unreadHeading={t("notReadYet")}
          />
        </DropdownMenuSubContent>
      </DropdownMenuSub>
    </>
  );
}

/** The same in the right-click menu. */
export function ChatReadByContextItem({ receipt }: { receipt: ChatMessageReceipt }) {
  const t = useTranslations("chat.receipts");
  const nameOf = useReaderName();
  return (
    <>
      <ContextMenuSeparator />
      <ContextMenuSub>
        <ContextMenuSubTrigger>
          <CheckCheck className={cn(receipt.state === "readByAll" && "text-primary")} />
          {t("readBy", { read: receipt.readIds.length, total: receipt.total })}
        </ContextMenuSubTrigger>
        <ContextMenuSubContent className={SUB_CONTENT_CLASS}>
          <ReaderList
            receipt={receipt}
            nameOf={nameOf}
            heading={(text) => <ContextMenuLabel className="text-muted-foreground text-xs">{text}</ContextMenuLabel>}
            separator={<ContextMenuSeparator />}
            readHeading={t("readHeading")}
            unreadHeading={t("notReadYet")}
          />
        </ContextMenuSubContent>
      </ContextMenuSub>
    </>
  );
}

/**
 * The names under "Read by", as plain text rows: they are information, not
 * actions, so they take no focus. Who has read it first, then "Not read yet".
 */
function ReaderList({
  receipt,
  nameOf,
  heading,
  separator,
  readHeading,
  unreadHeading,
}: {
  receipt: ChatMessageReceipt;
  nameOf: (userId: string) => string;
  heading: (text: string) => ReactNode;
  separator: ReactNode;
  readHeading: string;
  unreadHeading: string;
}) {
  return (
    <>
      {receipt.readIds.length > 0 && (
        <>
          {heading(readHeading)}
          <NameRows ids={receipt.readIds} nameOf={nameOf} />
        </>
      )}
      {receipt.readIds.length > 0 && receipt.unreadIds.length > 0 && separator}
      {receipt.unreadIds.length > 0 && (
        <>
          {heading(unreadHeading)}
          <NameRows ids={receipt.unreadIds} nameOf={nameOf} muted />
        </>
      )}
    </>
  );
}

function NameRows({ ids, nameOf, muted }: { ids: string[]; nameOf: (userId: string) => string; muted?: boolean }) {
  return (
    <ul className="px-2 pb-1">
      {ids.map((id) => (
        <li key={id} className={cn("truncate py-1 text-sm", muted && "text-muted-foreground")}>
          {nameOf(id)}
        </li>
      ))}
    </ul>
  );
}

/**
 * "Read by X of Y" in the long-press sheet: a row that unfolds the same
 * lists in place, since a sheet has no submenus.
 */
export function ChatReadBySheetItem({ receipt }: { receipt: ChatMessageReceipt }) {
  const t = useTranslations("chat.receipts");
  const nameOf = useReaderName();
  const [open, setOpen] = useState(false);
  const heading = (text: string) => <p className="text-muted-foreground px-3 pt-2 text-xs font-medium">{text}</p>;
  return (
    <div className="border-border mt-1 border-t pt-1">
      <Button
        variant="ghost"
        className="h-12 w-full justify-start gap-3 px-3 text-base"
        aria-expanded={open}
        onClick={() => setOpen((value) => !value)}
      >
        <CheckCheck className={cn("size-5", receipt.state === "readByAll" && "text-primary")} />
        {t("readBy", { read: receipt.readIds.length, total: receipt.total })}
        <ChevronDown className={cn("ml-auto size-4 transition-transform", open && "rotate-180")} aria-hidden />
      </Button>
      {open && (
        <div className="max-h-60 overflow-y-auto px-3 pb-2">
          <ReaderList
            receipt={receipt}
            nameOf={nameOf}
            heading={heading}
            separator={null}
            readHeading={t("readHeading")}
            unreadHeading={t("notReadYet")}
          />
        </div>
      )}
    </div>
  );
}
