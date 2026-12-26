import { isSigningOut } from "@oba/shared/libs/auth/session-recovery";

/** Has the version of the texts' shape in it: texts of an older shape are left alone. */
const KEY = "oba-mail-unsent-2";

/** Whether the sign-out under way only makes room for a new sign-in. */
let comesBack = false;

/** Keeps the text over the next sign-out too, for a user who is on the way to sign in again. */
export function keepOverSignOut(): void {
  comesBack = true;
}

/**
 * Whether this tab can keep text at all. A browser that blocks storage says so
 * only when it is used, and the page that leaves for a sign-in is the last
 * moment the user can still be told.
 */
export function canKeepUnsent(): boolean {
  try {
    sessionStorage.setItem(`${KEY}-probe`, "");
    sessionStorage.removeItem(`${KEY}-probe`);
    return true;
  } catch (error) {
    console.error("[mail] this tab cannot keep unsent text:", error);
    return false;
  }
}

/**
 * Keeps unsent text for this user in this tab, over the sign-in after a lost
 * or refused session, which loads the page again. It is not kept when the user
 * logs out, and nothing stays behind when there is no text. It runs as the
 * page leaves, so a full or blocked storage can only be logged.
 */
export function keepUnsent(userId: string, texts: Record<string, object>): void {
  const isEmpty = Object.values(texts).every((group) =>
    Object.values(group).every((text) => text === undefined)
  );
  try {
    if (isEmpty || (isSigningOut() && !comesBack)) sessionStorage.removeItem(KEY);
    else sessionStorage.setItem(KEY, JSON.stringify({ userId, texts }));
  } catch (error) {
    // rule-10-no-op -- reason: the page is leaving, so nobody can be told any more; the user was
    // warned before a sign-in when this tab cannot keep text (canKeepUnsent).
    console.error("[mail] unsent text could not be kept in this tab:", error);
  }
}

/**
 * Takes the kept text out, whoever it is from, and gives it to nobody but the
 * user who wrote it. Null means that nothing was kept for this user. Text that
 * cannot be read throws, so the caller can tell the user that it is lost.
 */
export function takeUnsent<T>(userId: string): T | null {
  const kept = sessionStorage.getItem(KEY);
  sessionStorage.removeItem(KEY);
  if (!kept) return null;
  const { userId: writer, texts } = JSON.parse(kept) as { userId: string; texts: T };
  return writer === userId ? texts : null;
}
