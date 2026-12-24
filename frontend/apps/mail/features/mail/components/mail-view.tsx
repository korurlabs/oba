"use client";

import { useTranslations } from "next-intl";
import { useMailParams } from "../hooks/use-mail-params";
import { useMails } from "../hooks/use-mails";
import type { MailView as View } from "../schemas";
import { MailList } from "./mail-list";

/**
 * One folder or shared mailbox: its list, with the open mail beside it. The
 * first mail is open until the user picks one. On a narrow window only one of
 * the two fits, so the list gives way once a mail is picked.
 */
export function MailView({ view }: { view: View }) {
  const t = useTranslations("mail");
  const [{ search, filter, mail: pickedId }, setParams] = useMailParams();
  const list = useMails({ view, search: search ?? undefined });
  // An unread mail stays in the unread list while it is open, although opening it marks it read.
  const mails = list.data?.data?.filter(
    (mail) => filter !== "unread" || mail.isUnread || mail.id === pickedId
  );
  const selectedId = pickedId ?? mails?.[0]?.id ?? null;

  return (
    <div className="flex min-h-0 flex-1 gap-3 p-3 pl-0 max-md:pl-3">
      <MailList
        view={view}
        mails={mails}
        isError={list.isError && !list.data}
        onRetry={() => void list.refetch()}
        selectedId={selectedId}
        // A pushed entry lets the browser's Back button return to the previous mail.
        onSelect={(mailId) => void setParams({ mail: mailId }, { history: "push" })}
        className="w-full lg:w-[392px] lg:shrink-0"
      />
      <section
        aria-label={t("reader")}
        className="bg-card hidden min-w-0 flex-1 flex-col overflow-hidden rounded-[20px] lg:flex"
      >
        <p className="text-muted-foreground m-auto text-sm">{t("chooseMail")}</p>
      </section>
    </div>
  );
}
