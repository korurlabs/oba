"use client";

import { useTranslations } from "next-intl";

import { useMembers } from "@/features/members/hooks/use-members";

import { UserLink } from "./entity-links";

/** A grey bar where a name will be, so a reader never sees a wrong word while names load. */
export function NamePlaceholder({ label }: { label: string }) {
  return (
    <span className="bg-muted inline-block h-4 w-24 animate-pulse rounded align-middle">
      <span className="sr-only">{label}</span>
    </span>
  );
}

/**
 * A member by name, linked to their sessions. A name the API sent with the id
 * shows as it is. Without one the member list names them: while it loads a
 * grey bar holds the place; when it could not be read the person is an
 * unknown user, since their absence then says nothing; only a list that
 * answered without them makes them a former member.
 */
export function MemberLink({
  userId,
  name,
  className,
}: {
  userId: string;
  name?: string | null;
  className?: string;
}) {
  if (name?.trim()) return <UserLink userId={userId} name={name} className={className} />;
  return <ListedMemberLink userId={userId} className={className} />;
}

function ListedMemberLink({ userId, className }: { userId: string; className?: string }) {
  const t = useTranslations("memberName");
  const members = useMembers();
  if (members.data === undefined) {
    if (members.error === null) return <NamePlaceholder label={t("loading")} />;
    return <UserLink userId={userId} name={null} className={className} />;
  }
  const member = (members.data.data ?? []).find((entry) => entry.userId === userId);
  return (
    <UserLink userId={userId} name={member?.displayName ?? t("former")} className={className} />
  );
}
