import type { Mail, MailContact } from "../schemas";

/** What parts addresses in a typed or pasted list. */
const SEPARATORS = /[,;\s]+/;

/** "Name <address>", of which only the address counts. */
const NAMED = /[^,;<>]*<([^<>]+)>/g;

/**
 * Adds the addresses of a typed or pasted text to a list. A name before an
 * address in angle brackets is dropped, since the server sends to the address.
 * An address that is there already, in any spelling of capitals, stays once.
 */
export function addAddresses(list: readonly string[], text: string): string[] {
  const parts = text.replace(NAMED, " $1 ").split(SEPARATORS);
  const result = [...list];
  for (const address of parts) {
    const isThere = result.some((known) => known.toLowerCase() === address.toLowerCase());
    if (address && !isThere) result.push(address);
  }
  return result;
}

/** Who a mail went to. A server that does not say gives only `contact`, its sender or recipient. */
export function recipientsOf(mail: Mail): { to: MailContact[]; cc: MailContact[] } {
  return { to: mail.to ?? (mail.isOutgoing ? [mail.contact] : []), cc: mail.cc ?? [] };
}

const sameAddresses = (one: readonly MailContact[], other: readonly MailContact[]): boolean => {
  const addresses = (contacts: readonly MailContact[]) =>
    [...new Set(contacts.map(({ address }) => address.toLowerCase()))].sort().join();
  return addresses(one) === addresses(other);
};

/**
 * Who gets a plain reply, and who gets a reply to all when that is somebody
 * else. `all` is null when there is no other choice than the plain reply.
 */
export function replyPeopleOf(mail: Mail): { replyTo: MailContact[]; all: MailContact[] | null } {
  const replyTo = mail.replyTo?.length ? mail.replyTo : [mail.contact];
  const all = mail.replyAll ? [...mail.replyAll.to, ...mail.replyAll.cc] : [];
  return { replyTo, all: all.length > 0 && !sameAddresses(all, replyTo) ? all : null };
}
