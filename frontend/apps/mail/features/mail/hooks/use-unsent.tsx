"use client";

import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { isSendUnclear, MailNotSentError } from "../lib/change-error";
import { keepUnsent, takeUnsent } from "../lib/kept-unsent";
import { mailOwner } from "../lib/mail-owner";
import { ReplyVersion, type ComposeValues, type Attachment } from "../schemas";
import { useMailOwner, usePageUser } from "./use-mail-owner";

/** The reply to one mail as the user left it. */
export type UnsentReply = {
  /** The version of the prepared reply that stands while the user typed nothing. */
  version: ReplyVersion;
  /** What the user typed; undefined while the prepared reply stands. */
  text: string | undefined;
  /** The files that go with it. */
  attachments: Attachment[];
  /** Whether it goes to everybody in the mail, not only to who gets a plain reply. */
  replyAll: boolean;
  lostFiles: Attachment[];
};

/** A mail as the user left it. */
export type UnsentMail = ComposeValues & {
  /** Files that are not stored, or were lost when the page was loaded again, which keeps text only. */
  lostFiles: Attachment[];
  /** What is typed in the To and Cc rows and not an address of the list yet; missing in text kept before. */
  typed?: TypedAddresses;
};

/** The text of an address row that is still being typed. */
export type TypedAddresses = { to: string; cc: string };

function loseFiles<T extends { attachments: Attachment[]; lostFiles: Attachment[] }>(
  texts: Texts<T>["all"]
): Texts<T>["all"] {
  const lose = (text: T) => ({
    ...text,
    attachments: [],
    lostFiles: [...text.lostFiles, ...text.attachments],
  });
  return Object.fromEntries(Object.entries(texts).map(([key, text]) => [key, text && lose(text)]));
}

const UNTOUCHED: UnsentReply = {
  version: ReplyVersion.normal,
  text: undefined,
  attachments: [],
  lostFiles: [],
  replyAll: false,
};

type Texts<T> = {
  all: Record<string, T | undefined>;
  set: (key: string, value: T | undefined) => void;
  update: (key: string, change: (value: T | undefined) => T) => void;
  putBack: (key: string, value: T) => void;
  putAllBack: (values: Texts<T>["all"]) => void;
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
  const putAllBack: Texts<T>["putAllBack"] = (values) => {
    setAll(values);
    setPutBackCount((count) => count + 1);
  };
  return { all, set, update, putBack, putAllBack, putBackCount };
}

const RepliesContext = createContext<Texts<UnsentReply> | null>(null);
const MailsContext = createContext<Texts<UnsentMail> | null>(null);

/**
 * A mail by the names and types of its files, the same in a draft that holds them under new ids.
 * The server keeps a draft's text and subject without the white space around them, so a
 * forward that starts with empty lines, or one of a mail without a subject ("Fwd: "), is still the
 * same mail when it comes back from Drafts.
 */
const namedContent = ({ attachments, ...rest }: SentContent) => {
  const files = attachments.map(({ name, contentType }) => ({ name, contentType }));
  const trimmed = { text: rest.text?.trim(), subject: rest.subject?.trim() };
  return JSON.stringify({ ...rest, ...trimmed, attachments: files });
};

/** A mail as it was last tried, by its files' ids and by their names; see `move`. */
type SentId = {
  content: string;
  named: string;
  isMoved?: boolean;
  sendId: string;
  /** The message about a failed try of this text, which goes along when the text moves. */
  messageId?: string;
  /** Tries that may have sent the mail: without an answer, with an unclear one, or on their way. */
  openTries: number;
};

/** Everything that makes it another mail: a changed text, file or recipient, or the choice to reply to all. */
type SentContent = {
  attachments: Attachment[];
  text?: string;
  to?: string[];
  cc?: string[];
  subject?: string;
  replyAll?: boolean;
};

type SendIds = {
  known: Map<string, SentId>;
  /** The id for one more try of this mail or reply as it is written now; a changed text or file is another mail. */
  startTry: (key: string, content: SentContent) => string;
  /** Whether a failed try may have sent the mail; after an unclear try it stays unclear until the server tells. */
  mayBeSent: (key: string, error: Error) => boolean;
  /** The mail was sent, so writing the same again is a new one. */
  forget: (key: string) => void;
  /** The text is now under another key, such as a draft's after a save, and is still the same mail. */
  move: (from: string, to: string) => void;
};

function createSendIds(): SendIds {
  const known: SendIds["known"] = new Map();
  return {
    known,
    startTry: (key, value) => {
      const content = JSON.stringify(value);
      const named = namedContent(value);
      const before = known.get(key);
      // A saved draft knows its files by new ids, so the first try after the save compares names.
      const isSame =
        before && (before.isMoved ? before.named === named : before.content === content);
      const sendId = isSame ? before.sendId : crypto.randomUUID();
      const messageId = before?.messageId ?? crypto.randomUUID();
      const openTries = (isSame ? before.openTries : 0) + 1;
      known.set(key, { content, named, sendId, messageId, openTries });
      return sendId;
    },
    mayBeSent: (key, error) => {
      const sent = known.get(key);
      const isUnclear = isSendUnclear(error);
      if (!sent || isUnclear) return isUnclear;
      sent.openTries = error instanceof MailNotSentError ? 0 : sent.openTries - 1;
      return sent.openTries > 0;
    },
    forget: (key) => void known.delete(key),
    move: (from, to) => {
      const sent = known.get(from);
      if (!sent) return;
      known.delete(from);
      known.set(to, { ...sent, isMoved: true });
    },
  };
}

const SendIdsContext = createContext<SendIds | null>(null);

/**
 * The changes of written text that are on their way: sending or saving a mail,
 * or deleting its draft. They are known above the pages, because the form that
 * started one may be gone and another one open with the same text by the time
 * it is answered.
 */
type OnItsWay = {
  keys: ReadonlySet<string>;
  /** Starts a change, unless one of the same text is on its way already. */
  start: (key: string) => boolean;
  end: (key: string, isDone: boolean) => void;
  /** Until when a busy mail server wants no further change; null after none was turned away. */
  busyUntil: number | null;
  setBusyUntil: (moment: number) => void;
  /** How many changes of a text succeeded. Its form closes when one more does. */
  doneCounts: Readonly<Record<string, number>>;
};

function useChangesOnTheirWay(): OnItsWay {
  // Two presses can come before the page shows that the first one counted.
  const running = useRef(new Set<string>());
  const [keys, setKeys] = useState<OnItsWay["keys"]>(new Set());
  const [doneCounts, setDoneCounts] = useState<OnItsWay["doneCounts"]>({});
  const [busyUntil, setBusyUntil] = useState<number | null>(null);
  const start: OnItsWay["start"] = (key) => {
    if (running.current.has(key)) return false;
    running.current.add(key);
    setKeys(new Set(running.current));
    return true;
  };
  const end: OnItsWay["end"] = (key, isDone) => {
    running.current.delete(key);
    setKeys(new Set(running.current));
    if (isDone) setDoneCounts((counts) => ({ ...counts, [key]: (counts[key] ?? 0) + 1 }));
  };
  return { keys, start, end, doneCounts, busyUntil, setBusyUntil };
}

const OnItsWayContext = createContext<OnItsWay | null>(null);
/** The organization the page last had. A lost session names none, and its text must stay in view. */
const LastOrganizationContext = createContext<string | null>(null);

type KeptTexts = {
  replies: Texts<UnsentReply>["all"];
  mails: Texts<UnsentMail>["all"];
  sendIds: { [key: string]: SentId };
};

/** The text kept over a new sign-in; Mail opens without it when it cannot be read. */
function takeKept(userId: string, onLost: () => void): KeptTexts | null {
  try {
    return takeUnsent<KeptTexts>(userId);
  } catch (error) {
    console.error("[mail] kept unsent text could not be read:", error);
    onLost();
    return null;
  }
}

/**
 * Keeps what the user wrote and did not send. It stands above the pages,
 * because every folder and the calendar is a page of its own: text kept in a
 * page is gone as soon as the user looks something up in another one. Text
 * also survives a new load of the page, such as a sign-in brings.
 */
export function UnsentProvider({ children }: { children: ReactNode }) {
  const t = useTranslations("problems");
  const userId = usePageUser();
  const organizationId = useOrganizationId();
  const [lastOrganizationId, setLastOrganizationId] = useState(organizationId);
  if (organizationId && organizationId !== lastOrganizationId) {
    setLastOrganizationId(organizationId);
  }
  const replies = useTexts<UnsentReply>();
  const mails = useTexts<UnsentMail>();

  const [sendIds] = useState(createSendIds);
  const latest = useRef({ replies, mails });
  useEffect(() => {
    latest.current = { replies, mails };
  });
  useEffect(() => {
    if (!userId) return;
    const kept = takeKept(userId, () => toast.error(t("unsentNotBack")));
    if (kept) {
      latest.current.replies.putAllBack(loseFiles(kept.replies));
      latest.current.mails.putAllBack(loseFiles(kept.mails));
      for (const [key, sent] of Object.entries(kept.sendIds)) sendIds.known.set(key, sent);
    }
    const keep = () => {
      const { replies, mails } = latest.current;
      const kept: KeptTexts = {
        replies: replies.all,
        mails: mails.all,
        sendIds: Object.fromEntries(sendIds.known),
      };
      keepUnsent(userId, kept);
    };
    window.addEventListener("pagehide", keep);
    return () => window.removeEventListener("pagehide", keep);
  }, [userId, sendIds, t]);

  return (
    <LastOrganizationContext value={lastOrganizationId}>
      <OnItsWayContext value={useChangesOnTheirWay()}>
        <SendIdsContext value={sendIds}>
          <RepliesContext value={replies}>
            <MailsContext value={mails}>{children}</MailsContext>
          </RepliesContext>
        </SendIdsContext>
      </OnItsWayContext>
    </LastOrganizationContext>
  );
}

/** Whose text the page shows. Unlike the owner of the mail, it stays when the session is lost. */
export function useTextOwner(): string {
  const owner = useMailOwner();
  const lastOwner = mailOwner(usePageUser(), useContext(LastOrganizationContext));
  return owner ?? lastOwner ?? "";
}

export function useOnItsWay(): OnItsWay {
  const onItsWay = useContext(OnItsWayContext);
  if (!onItsWay) throw new Error("Changing mail needs the UnsentProvider");
  return onItsWay;
}

/** The texts of the current owner, so none shows up under another. */
function useOwnTexts<T>(texts: Texts<T> | null) {
  const owner = useTextOwner();
  if (!texts) throw new Error("Unsent text needs the UnsentProvider");
  const keyOf = (id: string) => `${owner}/${id}`;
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
  const forget = () => replies.set(mailId, undefined);
  return [reply, change, forget] as const;
}

/** Names the text of a mail the user is writing, by the mail it is about or "new". */
export const mailTextKey = (owner: string, id: string) => `${owner}/mail/${id}`;

/** A mail the user is writing, by the mail it is about or "new"; undefined until the first change. */
export function useUnsentMail(id: string) {
  const mails = useOwnTexts(useContext(MailsContext));
  const textKey = mailTextKey(useTextOwner(), id);
  return {
    /** Names the text for the changes of it that are on their way. */
    textKey,
    /** How often it was sent, saved or deleted, by this form or by one that is gone. */
    doneCount: useOnItsWay().doneCounts[textKey] ?? 0,
    unsent: mails.get(id),
    setUnsent: (values: UnsentMail | undefined) => mails.set(id, values),
    putBack: (values: ComposeValues) => mails.putBack(id, { ...values, lostFiles: [] }),
  };
}

/**
 * The ids mail is sent under, by the key of the text. They are kept beside the
 * texts, so a mail that is sent again after a look at another page or after a
 * new sign-in is still the same mail.
 */
export function useSendIds(): SendIds {
  const sendIds = useContext(SendIdsContext);
  if (!sendIds) throw new Error("Sending mail needs the UnsentProvider");
  return sendIds;
}

/** Changes when an Undo put a written mail back, so the open form can take it over. */
export function usePutBackCount() {
  return useOwnTexts(useContext(MailsContext)).putBackCount;
}
