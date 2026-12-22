import {
  InboxNotificationKind,
  InboxNotificationKindSchema,
  type InboxNotification,
} from "../schemas";

type DirectKind = "CHAT_MENTION" | "REVIEW_REQUESTED";

export interface NotificationMessage {
  /** The message key inside the `inbox` block of the locale files. */
  key: `kinds.${InboxNotificationKind | "OTHER"}` | `direct.${DirectKind}`;
  /** The actor's name, or null when it is not known. */
  actor: string | null;
  subject: string;
}

/** The message that describes a notification, and the values it takes. */
export function notificationMessage({
  kind: rawKind,
  actor: rawActor,
  subject,
}: Pick<InboxNotification, "kind" | "actor" | "subject">): NotificationMessage {
  const actor = rawActor?.displayName?.trim() || null;
  const parsedKind = InboxNotificationKindSchema.safeParse(rawKind);
  if (!parsedKind.success) {
    return { key: "kinds.OTHER", actor, subject };
  }

  const kind = parsedKind.data;
  // A one-to-one chat has the sender's name as its subject, which would read
  // "Ada mentioned you in Ada".
  if (
    (kind === InboxNotificationKind.CHAT_MENTION ||
      kind === InboxNotificationKind.REVIEW_REQUESTED) &&
    actor === subject.trim()
  ) {
    return { key: `direct.${kind}`, actor, subject };
  }
  return { key: `kinds.${kind}`, actor, subject };
}
