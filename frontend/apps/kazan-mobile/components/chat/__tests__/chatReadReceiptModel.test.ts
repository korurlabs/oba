import { describe, expect, it } from "bun:test";
import {
  applyChatReadReceiptSignal,
  chatMessageReceipt,
  hasReadChatMessage,
} from "@/components/chat/chatReadReceiptModel";
import type {
  ChatReadReceiptResponse,
  ChatReadReceiptSignal,
  ChatReadReceiptsResponse,
} from "@/lib/schemas/chat";

const ME = "00000000-0000-0000-0000-00000000000a";
const ADA = "00000000-0000-0000-0000-00000000000b";
const ALAN = "00000000-0000-0000-0000-00000000000c";
const GRACE = "00000000-0000-0000-0000-00000000000d";
const JOINED = "2026-09-01T08:00:00Z";

const message = {
  id: "50000000-0000-0000-0000-000000000000",
  createdAt: "2026-12-01T09:00:00.123456Z",
  authorId: ME,
};

function reader(
  userId: string,
  lastReadAt: string | null,
  lastReadMessageId: string | null = null,
  memberSince: string = JOINED
): ChatReadReceiptResponse {
  return { userId, memberSince, lastReadAt, lastReadMessageId };
}

describe("hasReadChatMessage", () => {
  it("is false before the first read", () => {
    expect(hasReadChatMessage(reader(ADA, null), message)).toBe(false);
  });

  it("is true at the message itself", () => {
    expect(hasReadChatMessage(reader(ADA, message.createdAt, message.id), message)).toBe(true);
  });

  it("is true after the message", () => {
    expect(
      hasReadChatMessage(
        reader(ADA, "2026-12-01T09:05:00Z", "10000000-0000-0000-0000-000000000000"),
        message
      )
    ).toBe(true);
  });

  it("tells two messages of one millisecond apart by their microseconds", () => {
    // Read up to a message 0.4 µs older than this one: not read yet, though Date.parse sees one instant.
    expect(
      hasReadChatMessage(
        reader(ADA, "2026-12-01T09:00:00.1234556Z", "ffffffff-0000-0000-0000-000000000000"),
        message
      )
    ).toBe(false);
  });

  it("orders messages of the same instant by their ID, as PostgreSQL does", () => {
    const at = message.createdAt;
    expect(
      hasReadChatMessage(reader(ADA, at, "40000000-0000-0000-0000-000000000000"), message)
    ).toBe(false);
    expect(
      hasReadChatMessage(reader(ADA, at, "60000000-0000-0000-0000-000000000000"), message)
    ).toBe(true);
  });

  it("compares a position without a message ID by time alone", () => {
    expect(hasReadChatMessage(reader(ADA, "2026-12-01T10:00:00Z"), message)).toBe(true);
    expect(hasReadChatMessage(reader(ADA, "2026-12-01T08:00:00Z"), message)).toBe(false);
  });
});

describe("chatMessageReceipt", () => {
  const read = (userId: string) =>
    reader(userId, "2026-12-01T10:00:00Z", "10000000-0000-0000-0000-000000000000");

  it("is sent while nobody else has read it", () => {
    expect(
      chatMessageReceipt(message, [reader(ME, null), reader(ADA, null), reader(ALAN, null)])
    ).toEqual({
      state: "sent",
      readIds: [],
      unreadIds: [ADA, ALAN],
      total: 2,
    });
  });

  it("is read by some while one reader is missing", () => {
    expect(chatMessageReceipt(message, [read(ADA), reader(ALAN, null)])).toMatchObject({
      state: "readBySome",
      readIds: [ADA],
      unreadIds: [ALAN],
    });
  });

  it("is read by all once every reader has read it, the author not counted", () => {
    expect(chatMessageReceipt(message, [reader(ME, null), read(ADA), read(ALAN)])).toMatchObject({
      state: "readByAll",
      total: 2,
    });
  });

  it("leaves out readers who joined after the message", () => {
    const latecomer = reader(GRACE, null, null, "2026-12-01T09:30:00Z");
    expect(chatMessageReceipt(message, [read(ADA), latecomer])).toMatchObject({
      state: "readByAll",
      total: 1,
    });
  });

  it("counts a reader who joined in the same instant as the message", () => {
    const sameInstant = reader(GRACE, null, null, message.createdAt);
    expect(chatMessageReceipt(message, [sameInstant]).unreadIds).toEqual([GRACE]);
  });

  it("is sent with nobody to read it", () => {
    expect(chatMessageReceipt(message, [reader(ME, null)])).toEqual({
      state: "sent",
      readIds: [],
      unreadIds: [],
      total: 0,
    });
  });
});

describe("applyChatReadReceiptSignal", () => {
  const receipts: ChatReadReceiptsResponse = {
    channelId: "c",
    threadId: null,
    readers: [
      reader(ADA, "2026-12-01T09:00:00Z", "20000000-0000-0000-0000-000000000000"),
      reader(ALAN, null),
    ],
  };

  const signal = (
    userId: string,
    lastReadAt: string,
    lastReadMessageId: string
  ): ChatReadReceiptSignal => ({
    type: "READ_RECEIPT",
    channelId: "c",
    threadId: null,
    userId,
    lastReadAt,
    lastReadMessageId,
  });

  it("moves a reader forward", () => {
    const next = applyChatReadReceiptSignal(
      receipts,
      signal(ADA, "2026-12-01T09:10:00Z", "30000000-0000-0000-0000-000000000000")
    );
    expect(next).not.toBe("refetch");
    expect((next as ChatReadReceiptsResponse).readers[0]).toMatchObject({
      lastReadAt: "2026-12-01T09:10:00Z",
      lastReadMessageId: "30000000-0000-0000-0000-000000000000",
    });
  });

  it("gives a first position to a reader who had none", () => {
    const next = applyChatReadReceiptSignal(
      receipts,
      signal(ALAN, "2026-12-01T09:10:00Z", "30000000-0000-0000-0000-000000000000")
    ) as ChatReadReceiptsResponse;
    expect(next.readers[1]?.lastReadAt).toBe("2026-12-01T09:10:00Z");
  });

  it("ignores a late signal of an older position", () => {
    expect(
      applyChatReadReceiptSignal(
        receipts,
        signal(ADA, "2026-12-01T08:00:00Z", "30000000-0000-0000-0000-000000000000")
      )
    ).toBe(receipts);
  });

  it("asks for a refetch for a reader it does not know", () => {
    expect(
      applyChatReadReceiptSignal(
        receipts,
        signal(GRACE, "2026-12-01T09:10:00Z", "30000000-0000-0000-0000-000000000000")
      )
    ).toBe("refetch");
  });
});
