"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { useOutreachTestSends } from "../hooks/use-outreaches";
import { outreachErrorText } from "../lib/outreach-error";
import type { OutreachTestSend } from "../schemas";

/**
 * The tests of a mail outreach, newest first, each as it went out: when, to
 * whom, from which mailbox, the subject, the attachment names and, on
 * expand, the plain-text body. Every member sees them.
 */
export function OutreachTestSends({ outreachId }: { outreachId: string }) {
  const t = useTranslations("outreaches.testSends");
  const tOutreaches = useTranslations("outreaches");
  const tErrors = useTranslations("errors");
  const testSends = useOutreachTestSends(outreachId);
  const rows = testSends.data?.data;

  if (testSends.isError && rows === undefined) {
    return (
      <LoadError
        title={t("loadError")}
        message={outreachErrorText(testSends.error, tOutreaches, "errors.loadHint")}
        retryLabel={tErrors("tryAgain")}
        onRetry={() => void testSends.refetch()}
      />
    );
  }
  if (rows === undefined) {
    return <TableLoading label={t("loading")} />;
  }
  if (rows.length === 0) {
    return <p className="text-muted-foreground py-4 text-sm">{t("empty")}</p>;
  }
  return (
    <ul className="flex max-h-[60vh] flex-col gap-3 overflow-y-auto" aria-label={t("label")}>
      {rows.map((testSend) => (
        <li key={testSend.id}>
          <TestSendItem testSend={testSend} />
        </li>
      ))}
    </ul>
  );
}

/** One test send: the facts on top, the body behind a disclosure. */
function TestSendItem({ testSend }: { testSend: OutreachTestSend }) {
  const t = useTranslations("outreaches.testSends");
  const { formatDateTime } = useDateFormat();

  return (
    <div className="flex flex-col gap-2 rounded-md border p-3">
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
        <dt className="text-muted-foreground">{t("sentAt")}</dt>
        <dd className="tabular-nums">{formatDateTime(testSend.sentAt)}</dd>
        <dt className="text-muted-foreground">{t("sentTo")}</dt>
        <dd className="break-all">{testSend.sentTo}</dd>
        <dt className="text-muted-foreground">{t("sender")}</dt>
        <dd className="break-all">{testSend.mailSenderAddress ?? t("senderUnknown")}</dd>
        <dt className="text-muted-foreground">{t("subject")}</dt>
        <dd className="break-words">{testSend.subject}</dd>
        <dt className="text-muted-foreground">{t("attachments")}</dt>
        <dd className="break-words">
          {testSend.attachmentNames.length === 0
            ? t("noAttachments")
            : testSend.attachmentNames.join(", ")}
        </dd>
      </dl>
      <details>
        <summary className="cursor-pointer text-sm font-medium">{t("showBody")}</summary>
        <div className="bg-muted mt-2 max-h-[40vh] overflow-y-auto rounded-md p-3 text-sm break-words whitespace-pre-wrap">
          {testSend.body}
        </div>
      </details>
    </div>
  );
}
