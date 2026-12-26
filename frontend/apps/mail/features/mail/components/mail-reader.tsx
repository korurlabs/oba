"use client";

import { useState } from "react";
import { ArrowLeft, FileText } from "lucide-react";
import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { TableLoading } from "@oba/ui/sky/page-states";
import { cn } from "@/lib/utils";
import { isMailGone } from "../lib/change-error";
import { useDownloadFile, useSaveToDrive } from "../hooks/use-mail-changes";
import { useCancelledEvent, useIsSavedToDrive, useMail } from "../hooks/use-mails";
import { usePutBackCount, useTextOwner } from "../hooks/use-unsent";
import { shownFileName } from "../lib/calendar-file";
import { contactLabel } from "../lib/contact";
import {
  isDangerous,
  LONGEST,
  MailFolder,
  type Attachment,
  type ComposeValues,
  type Mail,
} from "../schemas";
import { BlockedMail } from "./blocked-mail";
import { ComposeForm } from "./compose-form";
import { MailAvatar } from "./mail-avatar";
import { MailHtml } from "./mail-html";
import { MailLoadError } from "./mail-load-error";
import { MailRecipients } from "./mail-recipients";
import { MailResponse } from "./mail-response";
import { MailSummary } from "./mail-summary";
import { MailToolbar } from "./mail-toolbar";

export type MailReaderProps = {
  /** The open mail, or null when the list has none. */
  mailId: string | null;
  /** Keeps a mail open that an answer moved to another place in the list. */
  onPick: (mailId: string) => void;
  /** Whether the pane writes a mail instead of showing one. */
  compose: "new" | "forward" | null;
  onForward: (mailId: string) => void;
  onClose: () => void;
  /** Shows the mail being written again, after its closing was undone. */
  onReopen: () => void;
  className?: string;
};

/**
 * The files a continued or forwarded mail takes along; the server refuses a shared mailbox's.
 * Each goes under the name the reader shows, so a calendar file without a name goes out as one.
 */
function filesOf({ mailbox, attachments }: Mail, invitationFileName: string): Attachment[] {
  if (mailbox) return [];
  return attachments.map((file) => ({ ...file, name: shownFileName(file, invitationFileName) }));
}

/** The pane beside the list: the open mail, or why there is none. */
export function MailReader({
  mailId,
  compose,
  onForward,
  onPick,
  onClose,
  onReopen,
  className,
}: MailReaderProps) {
  const t = useTranslations("mail");
  const textOwner = useTextOwner();
  const putBackCount = usePutBackCount();
  const { data, error, refetch } = useMail(mailId);
  // A draft stays open to be written on when it is sent, deleted or, by saving it, replaced
  // elsewhere: its text is on the screen, and is saved as a new one.
  const [draftId, setDraftId] = useState<string | null>(null);
  if (data?.data?.folder === MailFolder.drafts && draftId !== mailId) setDraftId(mailId);
  const isWrittenOn = mailId !== null && draftId === mailId;
  const mail = isMailGone(error) && !isWrittenOn ? undefined : data?.data;

  const shownName = (file: Attachment) => shownFileName(file, t("files.invitationFile"));

  // The contact of a sent mail is who received it, not who wrote it.
  const forwardedLine = ({ isOutgoing, contact }: Mail) =>
    t(isOutgoing ? "compose.forwardedTo" : "compose.forwarded", { name: contactLabel(contact) });

  const composeForm = (initial: ComposeValues, source: Mail | null, isCut = false) => {
    const unsentId = source?.id ?? "new";
    return (
      <ComposeForm
        // The form reads its text once, so another owner and a text that an Undo put
        // back each need a form of their own.
        key={`compose-${textOwner}-${unsentId}-${putBackCount}`}
        unsentId={unsentId}
        initial={initial}
        draftId={source?.folder === MailFolder.drafts && !isMailGone(error) ? source.id : null}
        leftOut={source?.mailbox ? source.attachments.map(shownName) : []}
        isCut={isCut || source?.isCut === true}
        onClose={onClose}
        onReopen={onReopen}
      />
    );
  };

  const forwardForm = (mail: Mail) => {
    const quoted = `\n\n${forwardedLine(mail)}\n\n${mail.text}`;
    const subject = mail.subject.startsWith("Fwd: ") ? mail.subject : `Fwd: ${mail.subject}`;
    const text = quoted.slice(0, LONGEST.text);
    const values = {
      from: mail.from,
      to: [],
      cc: [],
      subject,
      text,
      attachments: filesOf(mail, t("files.invitationFile")),
    };
    return composeForm(values, mail, quoted.length > LONGEST.text);
  };

  return (
    <section
      aria-label={t("reader")}
      className={cn("bg-card flex min-h-0 flex-col overflow-hidden rounded-[20px]", className)}
    >
      {compose === "new" ? (
        composeForm({ from: "own", to: [], cc: [], subject: "", text: "", attachments: [] }, null)
      ) : !mailId ? (
        <p className="text-muted-foreground m-auto text-sm">{t("chooseMail")}</p>
      ) : mail && isWrittenOn ? (
        composeForm(
          {
            from: mail.from,
            // A server that does not give a draft's own list names its one recipient in `contact`.
            to: mail.to?.map(({ address }) => address) ?? [mail.contact.address].filter(Boolean),
            cc: mail.cc?.map(({ address }) => address) ?? [],
            subject: mail.subject,
            text: mail.text,
            attachments: filesOf(mail, t("files.invitationFile")),
          },
          mail
        )
      ) : mail && isDangerous(mail) ? (
        <BlockedMail key={mail.id} mail={mail} onClose={onClose} />
      ) : mail && compose === "forward" ? (
        forwardForm(mail)
      ) : mail ? (
        <>
          <MailToolbar
            // A change still on its way closes its own mail, never one picked after it.
            key={`toolbar-${mail.id}`}
            mail={mail}
            onForward={() => onForward(mail.id)}
            onClose={onClose}
          />
          <MailContent key={mail.id} mail={mail} />
          <MailResponse
            key={`response-${mail.id}`}
            mail={mail}
            onAnswered={() => onPick(mail.id)}
          />
        </>
      ) : error ? (
        <div className="p-7">
          <Button variant="ghost" onClick={onClose} className="mb-3 -ml-3 lg:hidden">
            <ArrowLeft aria-hidden />
            {t("actions.back")}
          </Button>
          <MailLoadError error={error} onRetry={() => void refetch()} />
        </div>
      ) : (
        <div className="p-7">
          <TableLoading label={t("loading")} />
        </div>
      )}
    </section>
  );
}

function MailContent({ mail }: { mail: Mail }) {
  const t = useTranslations("mail");
  const { dayKey, relativeDay, formatDateTime, formatTime } = useDateFormat();
  const name = contactLabel(mail.contact);
  const isToday = relativeDay(dayKey(mail.date)) === "today";

  return (
    <article
      className={cn(
        "min-h-0 flex-1 overflow-auto px-5 pt-[18px] pb-4 sm:px-7",
        mail.html && "flex flex-col"
      )}
    >
      <h2 className="text-[23px] leading-[1.3]">{mail.subject || t("noSubject")}</h2>
      <CancelledEvent mail={mail} />
      <div className="mt-4 flex items-center gap-3">
        <MailAvatar name={mail.contact.name} className="size-10 rounded-[13px] text-[13px]" />
        <p className="min-w-0 flex-1 text-sm leading-[1.45]">
          <span className="font-medium">{mail.isOutgoing ? t("to", { name }) : name}</span>
          <br />
          <span className="text-muted-foreground text-[13px] break-all">
            {mail.contact.address}
          </span>
        </p>
        <time dateTime={mail.date} className="text-muted-foreground shrink-0 text-[13px]">
          {isToday ? t("todayAt", { time: formatTime(mail.date) }) : formatDateTime(mail.date)}
        </time>
      </div>
      <MailRecipients mail={mail} className="mt-1 pl-[52px]" />
      {mail.summary && <MailSummary summary={mail.summary} />}
      {mail.html ? (
        <MailHtml html={mail.html} />
      ) : (
        <div className="mt-[18px] flex max-w-[670px] flex-col gap-2.5 text-base leading-[1.6]">
          {mail.text.split(/\n{2,}/).map((paragraph, index) => (
            <p key={index} className="text-pretty whitespace-pre-line">
              {paragraph}
            </p>
          ))}
        </div>
      )}
      {mail.hasBlockedImages && (
        <p className="text-muted-foreground mt-3 text-sm">{t("html.picturesHidden")}</p>
      )}
      {mail.isCut && <p className="text-muted-foreground mt-3 text-sm">{t("isCut")}</p>}
      {mail.attachments.length > 0 && (
        <ul className="mt-3.5 flex flex-wrap gap-2">
          {mail.attachments.map((file) => (
            <li key={file.id} className="max-w-full">
              <AttachedFile mailId={mail.id} file={file} />
            </li>
          ))}
        </ul>
      )}
    </article>
  );
}

/** Says that the event of the mail was taken back, which its subject and text need not say. */
function CancelledEvent({ mail }: { mail: Mail }) {
  const t = useTranslations("mail.invitation");
  const tProblem = useTranslations("problems");
  const { isCancelled, error, retry } = useCancelledEvent(mail);
  if (error) {
    return (
      <p role="status" className="text-muted-foreground mt-2 text-sm">
        {t("unreadable")}{" "}
        <button
          type="button"
          onClick={retry}
          className="text-link underline underline-offset-[3px]"
        >
          {tProblem("retry")}
        </button>
      </p>
    );
  }
  if (!isCancelled) return null;
  return (
    <p
      role="status"
      className="bg-secondary mt-3 inline-block rounded-[10px] px-3 py-1.5 text-sm font-medium"
    >
      {t("cancelled")}
    </p>
  );
}

/** The attached file: its name downloads it, and one press keeps it in the company library. */
function AttachedFile({ mailId, file: received }: { mailId: string; file: Attachment }) {
  const t = useTranslations("mail");
  const file = { ...received, name: shownFileName(received, t("files.invitationFile")) };
  const save = useSaveToDrive(mailId, file.id);
  const download = useDownloadFile(mailId, file);
  const isSaved = useIsSavedToDrive(mailId, file.id);
  return (
    <div className="inline-flex max-w-full items-center gap-3 rounded-[13px] border py-[5px] pr-1.5 pl-3.5 text-sm">
      <FileText aria-hidden className="text-muted-foreground size-[17px] shrink-0" />
      <button
        type="button"
        disabled={download.isPending}
        aria-label={t("files.download", { name: file.name })}
        onClick={() => download.mutate()}
        className="focus-visible:ring-ring truncate rounded-sm outline-none hover:underline focus-visible:ring-2"
      >
        {file.name}
      </button>
      <Button
        variant="secondary"
        size="sm"
        disabled={isSaved || save.isPending || save.mustWait}
        onClick={() => save.mutate()}
        className="rounded-[9px] text-[13px] font-normal"
      >
        {isSaved ? t("savedToDrive") : t("saveToDrive")}
      </Button>
    </div>
  );
}
