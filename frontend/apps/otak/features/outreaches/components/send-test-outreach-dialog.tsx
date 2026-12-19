"use client";

import { useEffect, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle } from "lucide-react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Field, Input } from "@oba/ui/sky/field";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { useMailSenders } from "@/features/mail-senders/hooks/use-mail-senders";
import { mailSenderErrorText } from "@/features/mail-senders/lib/mail-sender-error";
import { useSendOutreachTest } from "../hooks/use-outreaches";
import { outreachErrorText } from "../lib/outreach-error";
import { OUTREACH_LIMITS, outreachTestSendRequestSchema, type OutreachListItem } from "../schemas";

export interface SendTestOutreachDialogProps {
  /** The DRAFT or FAILED mail outreach to test; null keeps the dialog closed. */
  outreach: OutreachListItem | null;
  onOpenChange: (open: boolean) => void;
}

/**
 * Sends the outreach's current mail, with its signature and attachments, as
 * a test from one of the organization's mail senders. The server takes only
 * an address of a member or a mail sender of the organization, so a test can
 * never reach the contact. The outreach itself stays as it is; the test is
 * kept on its "Test sends" tab.
 */
export function SendTestOutreachDialog({ outreach, onOpenChange }: SendTestOutreachDialogProps) {
  const [isPending, setIsPending] = useState(false);
  return (
    <Dialog open={outreach !== null} onOpenChange={(next) => !isPending && onOpenChange(next)}>
      <DialogContent className="sm:max-w-xl">
        {outreach && (
          // Keyed, so each open starts with the user's own address, without a
          // sender and without the last attempt's error.
          <SendTestForm
            key={outreach.id}
            outreach={outreach}
            onPendingChange={setIsPending}
            onClose={() => onOpenChange(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

interface SendTestFormProps {
  outreach: OutreachListItem;
  onPendingChange: (pending: boolean) => void;
  onClose: () => void;
}

function SendTestForm({ outreach, onPendingChange, onClose }: SendTestFormProps) {
  const t = useTranslations("outreaches");
  const tTest = useTranslations("outreaches.testDialog");
  const tSend = useTranslations("outreaches.sendDialog");
  const tSenders = useTranslations("mailSenders");
  const tErrors = useTranslations("errors");
  const senders = useMailSenders();
  const me = useGetMe();
  const sendTest = useSendOutreachTest();
  const [senderId, setSenderId] = useState<string | null>(null);
  // Null until the user types, so the own address shows once it has loaded.
  const [typedRecipient, setTypedRecipient] = useState<string | null>(null);
  const [recipientError, setRecipientError] = useState<string | null>(null);
  const isPending = sendTest.isPending;
  const recipient = typedRecipient ?? me.data?.data?.email ?? "";

  useEffect(() => {
    onPendingChange(isPending);
    return () => onPendingChange(false);
  }, [isPending, onPendingChange]);

  const rows = senders.data?.data ?? [];
  const error = sendTest.error;

  const handleSend = () => {
    if (senderId === null) return;
    const parsed = outreachTestSendRequestSchema.safeParse({ mailSenderId: senderId, recipient });
    if (!parsed.success) {
      setRecipientError(tTest("recipientInvalid"));
      return;
    }
    sendTest.mutate({ outreachId: outreach.id, data: parsed.data }, { onSuccess: onClose });
  };

  return (
    <>
      <DialogHeader>
        <DialogTitle className="break-words">
          {tTest("title", { title: outreach.title })}
        </DialogTitle>
        <DialogDescription>{tTest("description")}</DialogDescription>
      </DialogHeader>

      <Field
        label={tTest("recipient")}
        hint={tTest("recipientHint")}
        error={recipientError}
        className="w-full"
      >
        <Input
          type="email"
          value={recipient}
          maxLength={OUTREACH_LIMITS.recipientMax}
          disabled={isPending}
          aria-invalid={recipientError !== null}
          onChange={(event) => {
            setRecipientError(null);
            setTypedRecipient(event.target.value);
          }}
        />
      </Field>

      {senders.isError && senders.data === undefined ? (
        <LoadError
          title={tSenders("loadError")}
          message={mailSenderErrorText(senders.error, tSenders, "errors.loadHint")}
          retryLabel={tErrors("tryAgain")}
          onRetry={() => void senders.refetch()}
        />
      ) : senders.data === undefined ? (
        <TableLoading label={tSenders("loading")} />
      ) : rows.length === 0 ? (
        <div className="flex flex-col items-start gap-3">
          <p className="font-medium">{tSend("noSendersTitle")}</p>
          <p className="text-muted-foreground text-sm">{tSend("noSendersHint")}</p>
          <Button asChild variant="outline">
            <Link href={{ pathname: "/mail", query: { tab: "senders" } }}>
              {tSend("goToSenders")}
            </Link>
          </Button>
        </div>
      ) : (
        <fieldset className="flex max-h-[40vh] flex-col gap-1 overflow-y-auto">
          <legend className="mb-2 text-sm font-medium">{tSend("senderLegend")}</legend>
          {rows.map((sender) => (
            <label
              key={sender.id}
              className="hover:bg-muted has-[:checked]:border-primary flex cursor-pointer items-center gap-3 rounded-md border px-3 py-2"
            >
              <input
                type="radio"
                name="test-mail-sender"
                value={sender.id}
                checked={senderId === sender.id}
                disabled={isPending}
                onChange={() => setSenderId(sender.id)}
              />
              <span className="min-w-0 flex-1 truncate text-sm font-medium">
                {sender.mailAddress}
              </span>
              <span className="text-muted-foreground text-sm whitespace-nowrap">
                {tSenders(`types.${sender.type}`)}
              </span>
            </label>
          ))}
        </fieldset>
      )}

      {error !== null && (
        <Alert variant="destructive">
          <AlertTriangle aria-hidden="true" />
          <AlertTitle>{tTest("refusedTitle")}</AlertTitle>
          <AlertDescription>
            <p>{outreachErrorText(error, t, "toast.testError")}</p>
          </AlertDescription>
        </Alert>
      )}

      <DialogFooter>
        <Button type="button" variant="outline" disabled={isPending} onClick={onClose}>
          {t("form.cancel")}
        </Button>
        <Button type="button" disabled={isPending || senderId === null} onClick={handleSend}>
          {isPending ? tSend("sending") : tTest("send")}
        </Button>
      </DialogFooter>
    </>
  );
}
