"use client";

import { useEffect } from "react";
import { useMailParams } from "../hooks/use-mail-params";
import { useMarkMailRead } from "../hooks/use-mail-changes";
import { useMail, useMails } from "../hooks/use-mails";
import type { MailView as View } from "../schemas";
import { cn } from "@/lib/utils";
import { MailList } from "./mail-list";
import { MailReader } from "./mail-reader";

/**
 * One folder or shared mailbox: its list, with the open mail beside it. The
 * first mail is open until the user picks one. On a narrow window only one of
 * the two fits, so the list gives way once a mail is picked.
 */
export function MailView({ view }: { view: View }) {
  const [{ search, filter, mail: pickedId, compose }, setParams] = useMailParams();
  const list = useMails({ view, search: search ?? undefined });
  // An unread mail stays in the unread list while it is open, although opening it marks it read.
  const mails = list.data?.data?.filter(
    (mail) => filter !== "unread" || mail.isUnread || mail.id === pickedId
  );
  // An empty new mail stands beside the list without a mail being open.
  const selectedId = compose === "new" ? null : (pickedId ?? mails?.[0]?.id ?? null);
  const isPaneAsked = pickedId !== null || compose !== null;

  const { mutate: markRead } = useMarkMailRead();
  const isPickedUnread = useMail(pickedId).data?.data?.isUnread ?? false;
  // A mail counts as read once the user picked it, by a click or by its link;
  // the first mail that merely stands open does not.
  useEffect(() => {
    if (pickedId && isPickedUnread) markRead(pickedId);
  }, [pickedId, isPickedUnread, markRead]);

  return (
    <div className="flex min-h-0 flex-1 gap-3 p-3 pl-0 max-md:pl-3">
      <MailList
        view={view}
        mails={mails}
        isError={list.isError && !list.data}
        onRetry={() => void list.refetch()}
        selectedId={selectedId}
        // A pushed entry lets the browser's Back button return to the previous mail.
        onSelect={(mailId) => void setParams({ mail: mailId, compose: null }, { history: "push" })}
        className={cn("w-full lg:w-[392px] lg:shrink-0", isPaneAsked && "max-lg:hidden")}
      />
      <MailReader
        mailId={selectedId}
        compose={compose}
        onForward={(mailId) =>
          void setParams({ mail: mailId, compose: "forward" }, { history: "push" })
        }
        onPick={(mailId) => void setParams({ mail: mailId })}
        // Leaving a forwarded mail returns to that mail; anything else returns to the list.
        onClose={() =>
          void setParams(compose === "forward" ? { compose: null } : { mail: null, compose: null })
        }
        onReopen={() => void setParams({ mail: pickedId, compose })}
        className={cn("min-w-0 flex-1", !isPaneAsked && "max-lg:hidden")}
      />
    </div>
  );
}
