"use client";

import { Fragment, useId, useState } from "react";
import { useSession } from "next-auth/react";
import { useTranslations } from "next-intl";
import { recipientsOf } from "../lib/recipients";
import type { Mail, MailContact } from "../schemas";

/**
 * Who else got the mail, in one short line ("to you, Mert and 2 others") that
 * opens the whole To and Cc lists with their addresses, so no name stays cut.
 */
export function MailRecipients({ mail, className }: { mail: Mail; className?: string }) {
  const t = useTranslations("mail.recipients");
  const ownAddress = useSession().data?.user?.email?.toLowerCase();
  const [isOpen, setOpen] = useState(false);
  const listId = useId();
  const { to, cc } = recipientsOf(mail);
  const everybody = [...to, ...cc];
  // A server that does not give the lists, or a sent mail to one person whose name is above already.
  const isNamedAbove = mail.isOutgoing && everybody.length === 1;
  if ((!mail.to && !mail.cc) || everybody.length === 0 || isNamedAbove) return null;

  const isOwn = ({ address }: MailContact) => address.toLowerCase() === ownAddress;
  const names = [...everybody.filter(isOwn), ...everybody.filter((contact) => !isOwn(contact))]
    .map((contact) => (isOwn(contact) ? t("you") : contact.name))
    .filter((name, index, all) => all.indexOf(name) === index);
  const [first = "", second = ""] = names;
  const line =
    names.length === 1
      ? t("one", { first })
      : names.length === 2
        ? t("two", { first, second })
        : t("more", { first, second, count: names.length - 2 });
  const lists = [
    { key: "to", contacts: to },
    { key: "cc", contacts: cc },
  ] as const;

  return (
    <div className={className}>
      <button
        type="button"
        aria-expanded={isOpen}
        aria-controls={listId}
        onClick={() => setOpen((open) => !open)}
        className="text-muted-foreground focus-visible:ring-ring rounded-sm text-left text-[13px] break-words outline-none hover:underline focus-visible:ring-2"
      >
        {line}
      </button>
      {isOpen && (
        <dl
          id={listId}
          className="mt-1.5 grid grid-cols-[auto_minmax(0,1fr)] gap-x-3 gap-y-1 text-[13px]"
        >
          {lists
            .filter(({ contacts }) => contacts.length > 0)
            .map(({ key, contacts }) => (
              <Fragment key={key}>
                <dt className="text-muted-foreground">{t(key)}</dt>
                <dd>
                  <ul>
                    {contacts.map(({ name, address }) => (
                      <li key={address} className="break-all">
                        {name === address ? address : `${name} <${address}>`}
                      </li>
                    ))}
                  </ul>
                </dd>
              </Fragment>
            ))}
        </dl>
      )}
    </div>
  );
}
