/** Answers whether the interface language may change now. */
export type LanguageSwitchGuard = () => boolean;

const guards = new Set<LanguageSwitchGuard>();

/**
 * Lets a screen with unsaved work answer first when the user picks another
 * interface language. The switch renders the whole page again, which drops
 * whatever the screen holds, and it is neither a link nor a reload, so the
 * browser asks nothing. Returns the function that removes the guard.
 */
export function guardLanguageSwitch(guard: LanguageSwitchGuard): () => void {
  guards.add(guard);
  return () => {
    guards.delete(guard);
  };
}

/** Whether every screen on the page lets the language change. */
export function mayLanguageSwitch(): boolean {
  return [...guards].every((guard) => guard());
}
