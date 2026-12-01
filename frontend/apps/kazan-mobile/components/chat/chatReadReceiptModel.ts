import { compareChatVersions } from "@/hooks/queries/chatCache";
import type {
  ChatReadReceiptResponse,
  ChatReadReceiptSignal,
  ChatReadReceiptsResponse,
} from "@/lib/schemas/chat";

/**
 * How far a message of the reader has been read, like WhatsApp's ticks:
 * - `sent`: nobody else has read it yet (one tick);
 * - `readBySome`: some of its readers have (two grey ticks);
 * - `readByAll`: every reader has (two blue ticks).
 */
export type ChatReceiptState = "sent" | "readBySome" | "readByAll";

export interface ChatMessageReceipt {
  state: ChatReceiptState;
  /** Readers who have read the message, in the order the server lists them. */
  readIds: string[];
  /** Readers who have not read it yet. */
  unreadIds: string[];
  /** Everyone the message counts for: `readIds` and `unreadIds` together. */
  total: number;
}

/** The fields of a message a receipt depends on. */
export interface ChatReceiptMessage {
  id: string;
  createdAt: string;
  authorId: string;
}

/**
 * Orders (instant, id) positions as the server does: by the instant to the
 * nanosecond, then by the ID as PostgreSQL orders uuid values, byte by byte,
 * which is the order of their lower-case text.
 */
function comparePositions(aAt: string, aId: string, bAt: string, bId: string): number {
  const byTime = compareChatVersions(aAt, bAt);
  if (byTime !== 0) return byTime;
  const a = aId.toLowerCase();
  const b = bId.toLowerCase();
  return a < b ? -1 : a > b ? 1 : 0;
}

/**
 * True when the reader's position is at or after the message. A position
 * without its message ID (a read state from before the chat kept one) is
 * compared by time alone.
 */
export function hasReadChatMessage(
  reader: ChatReadReceiptResponse,
  message: ChatReceiptMessage
): boolean {
  if (!reader.lastReadAt) return false;
  if (!reader.lastReadMessageId)
    return compareChatVersions(reader.lastReadAt, message.createdAt) >= 0;
  return (
    comparePositions(reader.lastReadAt, reader.lastReadMessageId, message.createdAt, message.id) >=
    0
  );
}

/**
 * The receipt of one message: who among its readers has read it. Its author
 * is never one of them, and neither is anyone who joined after it was sent
 * (`memberSince` later than its `createdAt`), so a new member never turns an
 * old message grey again.
 */
export function chatMessageReceipt(
  message: ChatReceiptMessage,
  readers: readonly ChatReadReceiptResponse[]
): ChatMessageReceipt {
  const readIds: string[] = [];
  const unreadIds: string[] = [];
  for (const reader of readers) {
    if (reader.userId === message.authorId) continue;
    if (compareChatVersions(reader.memberSince, message.createdAt) > 0) continue;
    (hasReadChatMessage(reader, message) ? readIds : unreadIds).push(reader.userId);
  }
  const total = readIds.length + unreadIds.length;
  const state: ChatReceiptState =
    readIds.length === 0 ? "sent" : readIds.length === total ? "readByAll" : "readBySome";
  return { state, readIds, unreadIds, total };
}

/**
 * Applies a READ_RECEIPT to a conversation's cached receipts. A position only
 * moves forward, so a late or repeated signal changes nothing. `refetch`
 * means the reader is not in the cached list (a new member of the channel or
 * the thread), which only the server can tell the `memberSince` of.
 */
export function applyChatReadReceiptSignal(
  receipts: ChatReadReceiptsResponse,
  signal: ChatReadReceiptSignal
): ChatReadReceiptsResponse | "refetch" {
  const index = receipts.readers.findIndex((reader) => reader.userId === signal.userId);
  if (index < 0) return "refetch";
  const reader = receipts.readers[index]!;
  const newer =
    !reader.lastReadAt ||
    comparePositions(
      signal.lastReadAt,
      signal.lastReadMessageId,
      reader.lastReadAt,
      reader.lastReadMessageId ?? ""
    ) > 0;
  if (!newer) return receipts;
  const readers = receipts.readers.slice();
  readers[index] = {
    ...reader,
    lastReadAt: signal.lastReadAt,
    lastReadMessageId: signal.lastReadMessageId,
  };
  return { ...receipts, readers };
}
