"use client";

import { useMemo, useState, useSyncExternalStore } from "react";
import { useTranslations } from "next-intl";
import { useTheme } from "next-themes";
import { useShowPictures } from "../hooks/use-mail-changes";
import { mailDocument } from "../lib/mail-document";
import type { Mail } from "../schemas";

/** A picture that is not inside the mail. The page's policy lets no browser load it. */
const REMOTE_PICTURE = /<img\b[^>]*\ssrc="https?:/i;

const subscribeToNothing = () => () => undefined;

/**
 * A mail as its sender laid it out, in a frame that is a stranger to the page:
 * without `allow-scripts` nothing in it runs, and without `allow-same-origin`
 * it has no session, storage or page to reach. Because no script can measure
 * it from inside, it fills the pane and scrolls by itself.
 */
export function MailHtml({ mail, html }: { mail: Mail; html: string }) {
  const t = useTranslations("mail.html");
  const { resolvedTheme } = useTheme();
  // The server knows no theme and has no parser, and React does not mend a document it got wrong.
  const isClient = useSyncExternalStore(
    subscribeToNothing,
    () => true,
    () => false
  );
  const pictures = useShowPictures();
  const withPictures = pictures.data?.data;
  const shown = withPictures?.html ?? html;
  const hasHidden = mail.hasBlockedImages && !pictures.isSuccess;
  // The API still hides a picture it will not show at all, such as one over plain http, and
  // gives no layout at all when the pictures make it too long or unsafe to show.
  const hasFailed =
    pictures.isSuccess &&
    (!withPictures?.html || withPictures.hasBlockedImages || REMOTE_PICTURE.test(shown));
  const [nonce] = useState(() => crypto.randomUUID());
  const srcDoc = useMemo(
    () => (isClient ? mailDocument(shown, resolvedTheme === "dark", nonce) : undefined),
    [isClient, shown, resolvedTheme, nonce]
  );
  return (
    <>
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
      {hasHidden && (
        <p className="text-muted-foreground mt-3 text-sm">
          {t("picturesHidden")}{" "}
          <button
            type="button"
            disabled={pictures.isPending}
            onClick={() => pictures.mutate(mail.id)}
            className="text-link underline underline-offset-[3px]"
          >
            {t("showPictures")}
          </button>
        </p>
      )}
      {hasFailed && (
        <p role="status" className="text-muted-foreground mt-3 text-sm">
          {t("picturesFailed")}
        </p>
      )}
    </>
  );
}
