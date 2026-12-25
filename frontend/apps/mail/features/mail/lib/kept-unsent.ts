import { isSigningOut } from "@oba/shared/libs/auth/session-recovery";

/** Has the version of the texts' shape in it: texts of an older shape are left alone. */
const KEY = "oba-mail-unsent-1";

/**
 * Keeps unsent text for this user in this tab, over the sign-in after a lost
 * session, which loads the page again. It is not kept when the user
 * logs out, and nothing stays behind when there is no text.
 */
export function keepUnsent(userId: string, texts: Record<string, object>): void {
  const isEmpty = Object.values(texts).every((group) =>
    Object.values(group).every((text) => text === undefined)
  );
  if (isEmpty || isSigningOut()) sessionStorage.removeItem(KEY);
  else sessionStorage.setItem(KEY, JSON.stringify({ userId, texts }));
}

/** Takes the kept text out, whoever it is from, and gives it to nobody but the user who wrote it. */
export function takeUnsent<T>(userId: string): T | null {
  const kept = sessionStorage.getItem(KEY);
  sessionStorage.removeItem(KEY);
  if (!kept) return null;
  const { userId: writer, texts } = JSON.parse(kept) as { userId: string; texts: T };
  return writer === userId ? texts : null;
}
