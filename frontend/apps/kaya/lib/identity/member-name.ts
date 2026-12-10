import type { useTranslations } from "next-intl";

/** The translator of the `memberName` messages, the words of {@link memberName}. */
export type MemberNameTranslator = ReturnType<typeof useTranslations<"memberName">>;

/** Who did it, from the member list; a user who left the organization is no longer listed. */
export function memberName(
  t: MemberNameTranslator,
  userId: string | null | undefined,
  names: ReadonlyMap<string, string>
) {
  if (!userId) return t("unknown");
  return names.get(userId) ?? t("former");
}
