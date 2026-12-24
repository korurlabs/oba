"use client";

import { createContext, useContext, useState, type ReactNode } from "react";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { ReplyVersion, type ComposeValues } from "../schemas";

/** The reply to one mail as the user left it. */
export type UnsentReply = {
  /** The version of the prepared reply that stands while the user typed nothing. */
  version: ReplyVersion;
  /** What the user typed; undefined while the prepared reply stands. */
  text: string | undefined;
  /** Whether the prepared attachment goes with the reply. */
  hasAttachment: boolean;
};

const UNTOUCHED: UnsentReply = {
  version: ReplyVersion.normal,
  text: undefined,
  hasAttachment: true,
};

type Texts<T> = {
  all: Record<string, T | undefined>;
  set: (key: string, value: T | undefined) => void;
};

function useTexts<T>(): Texts<T> {
  const [all, setAll] = useState<Texts<T>["all"]>({});
  return { all, set: (key, value) => setAll((before) => ({ ...before, [key]: value })) };
}

const RepliesContext = createContext<Texts<UnsentReply> | null>(null);
const MailsContext = createContext<Texts<ComposeValues> | null>(null);

/**
 * Keeps what the user wrote and did not send. It stands above the pages,
 * because every folder and the calendar is a page of its own: text kept in a
 * page is gone as soon as the user looks something up in another one.
 */
export function UnsentProvider({ children }: { children: ReactNode }) {
  return (
    <RepliesContext value={useTexts<UnsentReply>()}>
      <MailsContext value={useTexts<ComposeValues>()}>{children}</MailsContext>
    </RepliesContext>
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
  };
}

export function useUnsentReply(mailId: string) {
  const replies = useOwnTexts(useContext(RepliesContext));
  const reply = replies.get(mailId) ?? UNTOUCHED;
  const change = (part: Partial<UnsentReply>) => replies.set(mailId, { ...reply, ...part });
  return [reply, change] as const;
}

/** A mail the user is writing, by the mail it is about or "new"; undefined until the first change. */
export function useUnsentMail(id: string) {
  const mails = useOwnTexts(useContext(MailsContext));
  return [mails.get(id), (values: ComposeValues | undefined) => mails.set(id, values)] as const;
}
