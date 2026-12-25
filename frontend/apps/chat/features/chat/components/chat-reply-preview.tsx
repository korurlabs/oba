"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Image as ImageIcon } from "lucide-react";
import type { AttachmentResponse } from "@oba/shared/features/attachments/schemas";
import { cn } from "@oba/ui/lib/utils";
import { UserAvatar, type UserAvatarUser } from "@/components/ui/user-avatar";
import { chatMessagePlainText, chatSnippetText, isChatEntryCard, type ChatTextLabels } from "../lib/chat-message-text";
import { chatPersonTone } from "../lib/chat-person-tone";
import { chatUserDisplayName } from "../lib/render-chat-markdown";
import type { ChatMessageResponse, ChatReplyPreviewResponse, ChatUserResponse } from "../schemas";
import { isChatImageType } from "./chat-attachments";
import { useChatTextLabels } from "../hooks/use-chat-text-labels";

/** The server's snippet length for a quoted message. */
const SNIPPET_LENGTH = 200;

/**
 * The quote of a loaded message, for a reply this tab has not sent yet: the
 * server builds the snippet of a sent reply, with its tokens as names. Like
 * the server, it carries no files for a deleted message or a card entry.
 */
export function chatReplyPreviewOf(message: ChatMessageResponse, labels: ChatTextLabels): ChatReplyPreviewResponse {
  // An attachment-only message has an empty snippet, as the server builds it.
  const text = chatMessagePlainText(message, labels, { withFileNames: false });
  return {
    messageId: message.id,
    deleted: message.deleted,
    authorId: message.author?.userId ?? null,
    snippet: text.slice(0, SNIPPET_LENGTH),
    attachments: message.deleted || isChatEntryCard(message) ? [] : message.attachments,
  };
}

/**
 * The line a quote shows: the quoted text, or for a message without text
 * "Photo" when its first file is an image and "Attachment" otherwise.
 */
export function chatQuoteText(
  text: string,
  attachments: readonly AttachmentResponse[],
  labels: { photo: string; attachment: string },
): string {
  if (text) return text;
  return isChatImageType(attachments[0]?.contentType) ? labels.photo : labels.attachment;
}

/** The first image of a message, which a quote shows as its thumbnail. */
export function chatQuoteImage(attachments: readonly AttachmentResponse[]): AttachmentResponse | null {
  return attachments.find((attachment) => isChatImageType(attachment.contentType)) ?? null;
}

/** The frame every quote shares: an accent bar on the left over a muted background. */
const QUOTE_FRAME =
  "border-primary bg-muted/50 flex min-w-0 items-center gap-2 rounded-none border-l-2 px-2 py-1 text-xs";

interface ChatQuoteProps {
  /**
   * The quoted author, shown as avatar and name on the first row; left out
   * where a line above the quote already names the author.
   */
  author?: { user: UserAvatarUser; name: string };
  /** Shown on at most two lines, cut with an ellipsis. */
  text: string;
  /** The quoted message's first image; null shows no thumbnail. */
  image: AttachmentResponse | null;
  className?: string;
}

/**
 * A quoted message as the reply bar and the line above a reply show it: the
 * author's avatar and name as one unit when given, the text on at most two
 * lines, and a small thumbnail of its first image. Built from spans, so it may
 * sit inside a button.
 */
export function ChatQuote({ author, text, image, className }: ChatQuoteProps) {
  // A signed URL that failed to load hides the thumbnail; a fresh URL tries again.
  const [failedUrl, setFailedUrl] = useState<string | null>(null);
  const showImage = image !== null && image.url !== failedUrl;

  return (
    <span className={cn(QUOTE_FRAME, className)}>
      <span className="flex min-w-0 flex-1 flex-col gap-1">
        {author && (
          <UserAvatar
            user={author.user}
            size="xs"
            name={author.name}
            nameClassName="text-primary font-semibold"
          />
        )}
        <span className="text-muted-foreground line-clamp-2 break-words">{text}</span>
      </span>
      {showImage && (
        // eslint-disable-next-line @next/next/no-img-element -- reason: short-lived signed storage URLs, not routed through the Next image optimizer, as in the chat attachments
        <img
          src={image.url}
          alt={image.fileName}
          loading="lazy"
          onError={() => setFailedUrl(image.url)}
          className="size-10 shrink-0 object-cover"
        />
      )}
    </span>
  );
}

interface ChatReplyPreviewProps {
  replyTo: ChatReplyPreviewResponse;
  /** Users of the replying message; the quoted author is among them. */
  users: Record<string, ChatUserResponse>;
  /** Scrolls to the quoted message, loading the messages around it when needed. */
  onJump?: (messageId: string) => void;
  className?: string;
}

/** The line that bends from the replying author's avatar up to the quoted message. */
const REPLY_CONNECTOR = (
  <span
    aria-hidden
    className="mt-1.5 h-2 w-[22px] shrink-0 rounded-tl-[4px] border-t-[1.5px] border-l-[1.5px] border-chat-border"
  />
);

/** The line starts over the avatar column, so the connector meets the avatar. */
const REPLY_LINE = "relative -ml-7 flex max-w-[calc(100%+1.75rem)] min-w-0 items-center gap-1.5 text-xs text-chat-muted";

/**
 * The line above a reply: a connector from the replying author's avatar, the
 * quoted author's avatar and name, and one line of the quoted text. Clicking
 * it goes to the original. A deleted original shows only that it was deleted.
 */
export function ChatReplyPreview({ replyTo, users, onJump, className }: ChatReplyPreviewProps) {
  const t = useTranslations("chat");
  const labels = useChatTextLabels();

  if (replyTo.deleted) {
    return (
      <div className={cn(REPLY_LINE, className)}>
        {REPLY_CONNECTOR}
        <span className="truncate italic">{t("reply.deleted")}</span>
      </div>
    );
  }

  const author = replyTo.authorId ? users[replyTo.authorId] : undefined;
  const authorName = chatUserDisplayName(author, labels.unknownMember);
  const tone = replyTo.authorId ? chatPersonTone(replyTo.authorId) : null;
  // REST message pages are not parsed with Zod, so the schema's empty default
  // does not reach them; an API that predates quoted files omits the field.
  const attachments = replyTo.attachments ?? [];
  const text = chatQuoteText(chatSnippetText(replyTo.snippet, labels), attachments, {
    photo: t("reply.photo"),
    attachment: t("reply.attachmentOnly"),
  });

  return (
    <button
      type="button"
      onClick={onJump ? () => onJump(replyTo.messageId) : undefined}
      disabled={!onJump}
      aria-label={t("reply.jump", { name: authorName })}
      className={cn(
        REPLY_LINE,
        "focus-visible:ring-ring rounded-[2px] text-left enabled:hover:text-chat-foreground focus-visible:ring-2 focus-visible:outline-none disabled:cursor-default",
        className,
      )}
    >
      {REPLY_CONNECTOR}
      <UserAvatar
        user={{
          firstName: author?.firstName ?? undefined,
          lastName: author?.lastName ?? undefined,
          email: author?.email ?? undefined,
        }}
        showName={false}
        avatarClassName="size-3.5"
        fallbackClassName={cn("text-[6px] font-bold", tone?.avatar)}
      />
      <span className={cn("max-w-[45%] shrink-0 truncate font-semibold", tone?.name)}>{authorName}</span>
      {chatQuoteImage(attachments) && <ImageIcon className="size-3 shrink-0" aria-hidden />}
      <span className="min-w-0 truncate">{text}</span>
    </button>
  );
}
