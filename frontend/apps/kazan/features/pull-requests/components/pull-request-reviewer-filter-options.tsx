"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertCircle, Loader2 } from "lucide-react";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { Checkbox } from "@/components/ui/checkbox";
import { getDisplayName, UserAvatar } from "@/components/ui/user-avatar";
import { useChatMembers } from "@/features/chat/hooks/use-chat-messages";
import type { ChatMemberResponse } from "@/features/chat/schemas";
import { cn } from "@/lib/utils";

/** A person the Reviewer field offers: a member of the organization, or a chosen reviewer. */
type ReviewerOption = Pick<ChatMemberResponse, "userId" | "firstName" | "lastName" | "email">;

const OPTION_ROW_CLASS = "flex items-center gap-2.5 rounded-[6px] px-2 py-1.5 text-sm transition-colors";

function optionName(option: ReviewerOption): string {
  return getDisplayName({
    firstName: option.firstName ?? undefined,
    lastName: option.lastName ?? undefined,
    email: option.email ?? undefined,
  });
}

interface PullRequestReviewerFilterOptionsProps {
  /** The chosen reviewers' user IDs. */
  chosen: string[];
  /** Adds the reviewer to the choice, or removes it when it is chosen. */
  onToggle: (userId: string) => void;
}

/**
 * The Reviewer pane of the pull requests channel's filter: the
 * organization's members with a search, any number of whom can be chosen. A
 * share naming any chosen reviewer is kept. Every member is offered, as on the
 * share form's reviewer picker, so a reviewer can be chosen before anyone has
 * named them. A chosen reviewer who is no member any more stays listed, so the
 * choice can be cleared. It fills the options column of
 * `ChatChannelFilterPopover`.
 */
export function PullRequestReviewerFilterOptions({ chosen, onToggle }: PullRequestReviewerFilterOptionsProps) {
  const tFilters = useTranslations("filters");
  const [optionSearch, setOptionSearch] = useState("");

  const membersQuery = useChatMembers();
  const options = useMemo((): ReviewerOption[] => {
    const members = membersQuery.data ?? [];
    const memberIds = new Set(members.map((member) => member.userId));
    const formerMembers = chosen
      .filter((userId) => !memberIds.has(userId))
      .map((userId) => ({ userId, firstName: null, lastName: null, email: null }));
    return [...formerMembers, ...members];
  }, [membersQuery.data, chosen]);

  const needle = optionSearch.toLowerCase();
  const visibleOptions = options.filter(
    (option) =>
      chosen.includes(option.userId) ||
      optionName(option).toLowerCase().includes(needle) ||
      (option.email ?? "").toLowerCase().includes(needle),
  );

  return (
    <>
      <div className="border-b px-3 py-2">
        <SenseySearchInput
          placeholder={tFilters("searchOptions")}
          value={optionSearch}
          onSearchChange={(value) => setOptionSearch(value ?? "")}
        />
      </div>
      <div className="flex-1 overflow-y-auto px-3 py-2">
        <ReviewerOptionList
          options={visibleOptions}
          chosen={chosen}
          isLoading={membersQuery.isLoading}
          isUnavailable={membersQuery.isError}
          onToggle={onToggle}
        />
      </div>
      <div className="text-muted-foreground shrink-0 border-t px-3 py-1.5 text-right text-xs">
        {tFilters("optionCount", { visible: visibleOptions.length, total: options.length })}
      </div>
    </>
  );
}

function ReviewerOptionList({
  options,
  chosen,
  isLoading,
  isUnavailable,
  onToggle,
}: {
  options: ReviewerOption[];
  chosen: string[];
  isLoading: boolean;
  /** The members failed to load: chosen reviewers stay listed, so they can be cleared. */
  isUnavailable: boolean;
  onToggle: (userId: string) => void;
}) {
  const t = useTranslations("pullRequests.filters");
  const tFilters = useTranslations("filters");
  const tCommon = useTranslations("common");
  const tMessage = useTranslations("chat.message");

  return (
    <div className="space-y-1">
      {isUnavailable && (
        <p role="alert" className="text-destructive flex items-start gap-1.5 px-2 py-1 text-xs">
          <AlertCircle className="mt-px h-3.5 w-3.5 shrink-0" aria-hidden />
          {t("reviewersUnavailable")}
        </p>
      )}
      {options.map((option) => {
        const name = optionName(option) || tMessage("unknownMember");
        return (
          <label
            key={option.userId}
            title={option.email ?? undefined}
            className={cn(OPTION_ROW_CLASS, "hover:bg-app-menu-hover cursor-pointer")}
          >
            <Checkbox checked={chosen.includes(option.userId)} onCheckedChange={() => onToggle(option.userId)} />
            <UserAvatar
              user={{
                firstName: option.firstName ?? undefined,
                lastName: option.lastName ?? undefined,
                email: option.email ?? undefined,
              }}
              size="xs"
              name={name}
              className="flex-1 gap-2.5"
              nameClassName="text-inherit text-[length:inherit] font-normal"
            />
          </label>
        );
      })}
      {isLoading ? (
        <div role="status" className="flex justify-center py-2">
          <Loader2 className="text-muted-foreground h-4 w-4 animate-spin" aria-hidden />
          <span className="sr-only">{tCommon("loading")}</span>
        </div>
      ) : (
        options.length === 0 &&
        !isUnavailable && (
          <p className="text-muted-foreground px-2 py-8 text-center text-sm">{tFilters("noMembers")}</p>
        )
      )}
    </div>
  );
}
