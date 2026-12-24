"use client";

import { createContext, useContext, useState, type ReactNode } from "react";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { ReplyVersion, type ComposeValues, type Attachment } from "../schemas";

/** The reply to one mail as the user left it. */
export type UnsentReply = {
  /** The version of the prepared reply that stands while the user typed nothing. */
  version: ReplyVersion;
  /** What the user typed; undefined while the prepared reply stands. */
  text: string | undefined;
  /** The files that go with it. */
  attachments: Attachment[];
};

const UNTOUCHED: UnsentReply = {
  version: ReplyVersion.normal,
  text: undefined,
  attachments: [],
};

type Texts<T> = {
  all: Record<string, T | undefined>;
  set: (key: string, value: T | undefined) => void;
  update: (key: string, change: (value: T | undefined) => T) => void;
  putBack: (key: string, value: T) => void;
  /** How often a text was put back. A form reads its text once, so each time needs a new form. */
  putBackCount: number;
};

function useTexts<T>(): Texts<T> {
  const [all, setAll] = useState<Texts<T>["all"]>({});
  const [putBackCount, setPutBackCount] = useState(0);
  const set: Texts<T>["set"] = (key, value) => setAll((before) => ({ ...before, [key]: value }));
  const update: Texts<T>["update"] = (key, change) =>
    setAll((before) => ({ ...before, [key]: change(before[key]) }));
  const putBack: Texts<T>["putBack"] = (key, value) => {
    set(key, value);
    setPutBackCount((count) => count + 1);
  };
  return { all, set, update, putBack, putBackCount };
}

const RepliesContext = createContext<Texts<UnsentReply> | null>(null);
const MailsContext = createContext<Texts<ComposeValues> | null>(null);

type SendIds = {
  /** The id of this mail or reply as it is written now; a changed text is another mail. */
  of: (key: string, content: unknown) => string;
  /** The mail was sent, so writing the same again is a new one. */
  forget: (key: string) => void;
};

function createSendIds(): SendIds {
  const known = new Map<string, { content: string; sendId: string }>();
  return {
    of: (key, value) => {
      const content = JSON.stringify(value);
      const before = known.get(key);
      if (before?.content === content) return before.sendId;
      const sendId = crypto.randomUUID();
      known.set(key, { content, sendId });
      return sendId;
    },
    forget: (key) => void known.delete(key),
  };
}

const SendIdsContext = createContext<SendIds | null>(null);

/**
 * Keeps what the user wrote and did not send. It stands above the pages,
 * because every folder and the calendar is a page of its own: text kept in a
 * page is gone as soon as the user looks something up in another one.
 */
export function UnsentProvider({ children }: { children: ReactNode }) {
  const [sendIds] = useState(createSendIds);
  return (
    <SendIdsContext value={sendIds}>
      <RepliesContext value={useTexts<UnsentReply>()}>
        <MailsContext value={useTexts<ComposeValues>()}>{children}</MailsContext>
      </RepliesContext>
    </SendIdsContext>
  );
}

/** The texts of the current organization, so none shows up under another. */
function useOwnTexts<T>(texts: Texts<T> | null) {
  const organizationId = useOrganizationId();
  if (!texts) throw new Error("Unsent text needs the UnsentProvider");
  const keyOf = (id: string) => `${organizationId}/${id}`;
  return {
    get: (id: string) => texts.all[keyOf(id)],
    set: (id: string, value: T | undefined) => texts.set(keyOf(id), value),
    update: (id: string, change: (value: T | undefined) => T) => texts.update(keyOf(id), change),
    putBack: (id: string, value: T) => texts.putBack(keyOf(id), value),
    putBackCount: texts.putBackCount,
  };
}

export function useUnsentReply(mailId: string) {
  const replies = useOwnTexts(useContext(RepliesContext));
  const reply = replies.get(mailId) ?? UNTOUCHED;
  // The part can depend on what stands by then, as two files can arrive one after the other.
  const change = (part: Partial<UnsentReply> | ((now: UnsentReply) => Partial<UnsentReply>)) =>
    replies.update(mailId, (now = UNTOUCHED) => ({
      ...now,
      ...(typeof part === "function" ? part(now) : part),
    }));
  return [reply, change] as const;
}

/** A mail the user is writing, by the mail it is about or "new"; undefined until the first change. */
export function useUnsentMail(id: string) {
  const mails = useOwnTexts(useContext(MailsContext));
  return {
    unsent: mails.get(id),
    setUnsent: (values: ComposeValues | undefined) => mails.set(id, values),
    putBack: (values: ComposeValues) => mails.putBack(id, values),
  };
}

/**
 * The ids mail is sent under. They are kept beside the texts, so a mail that
 * is sent again after a look at another page is still the same mail.
 */
export function useSendIds(): SendIds {
  const organizationId = useOrganizationId();
  const sendIds = useContext(SendIdsContext);
  if (!sendIds) throw new Error("Sending mail needs the UnsentProvider");
  return {
    of: (key, content) => sendIds.of(`${organizationId}/${key}`, content),
    forget: (key) => sendIds.forget(`${organizationId}/${key}`),
  };
}

/** Changes when an Undo put a written mail back, so the open form can take it over. */
export function usePutBackCount() {
  return useOwnTexts(useContext(MailsContext)).putBackCount;
}
