"use client";

import { useMemo, useState, useSyncExternalStore } from "react";
import { useTranslations } from "next-intl";
import { useTheme } from "next-themes";
import { mailDocument } from "../lib/mail-document";

const subscribeToNothing = () => () => undefined;

/**
 * A mail as its sender laid it out, in a frame that is a stranger to the page:
 * without `allow-scripts` nothing in it runs, and without `allow-same-origin`
 * it has no session, storage or page to reach. Because no script can measure
 * it from inside, it fills the pane and scrolls by itself.
 */
export function MailHtml({ html }: { html: string }) {
  const t = useTranslations("mail.html");
  const { resolvedTheme } = useTheme();
  // The server knows no theme and has no parser, and React does not mend a document it got wrong.
  const isClient = useSyncExternalStore(
    subscribeToNothing,
    () => true,
    () => false
  );
  const [nonce] = useState(() => crypto.randomUUID());
  const srcDoc = useMemo(
    () => (isClient ? mailDocument(html, resolvedTheme === "dark", nonce) : undefined),
    [isClient, html, resolvedTheme, nonce]
  );
  return (
    <iframe
      // A new document in a frame that is loaded already, such as the other theme or the next
      // mail, is a navigation of a sandboxed frame, and the browser adds it to the tab's history:
      // Back would then step through the frame instead of returning to the previous mail. A new
      // frame for each document adds no entry.
      key={srcDoc}
      title={t("title")}
      sandbox="allow-popups allow-popups-to-escape-sandbox"
      referrerPolicy="no-referrer"
      srcDoc={srcDoc}
      // A frame that scrolls has to be reachable without a mouse.
      tabIndex={0}
      className="focus-visible:ring-ring mt-[18px] min-h-80 w-full flex-1 rounded-sm outline-none focus-visible:ring-2"
    />
  );
}
