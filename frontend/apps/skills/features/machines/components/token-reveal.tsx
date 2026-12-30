"use client";

import { useTranslations } from "next-intl";
import { useState } from "react";
import { Check, Copy, KeyRound } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";

import { TOKEN_COMMAND, TOKEN_LINE_START } from "./machine-text";

/** A value to copy, with its label and the copy button's name for assistive technology. */
function CopyBlock({
  label,
  copyLabel,
  value,
}: {
  label: string;
  copyLabel: string;
  value: string;
}) {
  const t = useTranslations("machines");
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
      setError(null);
    } catch (failure: unknown) {
      console.warn("[machines] Copy to the clipboard failed", failure);
      setError(t("tokenReveal.copyFailed"));
    }
  };
  return (
    <div className="flex flex-col gap-1.5">
      <span className="text-sm font-medium">{label}</span>
      <div className="flex items-start gap-2">
        <code className="bg-muted min-w-0 flex-1 rounded-md px-2 py-1.5 font-mono text-xs break-all select-all">
          {value}
        </code>
        <Button variant="outline" size="icon-sm" onClick={() => void copy()} aria-label={copyLabel}>
          {copied ? (
            <Check className="size-4" aria-hidden />
          ) : (
            <Copy className="size-4" aria-hidden />
          )}
        </Button>
      </div>
      {error !== null && (
        <span className="text-error text-xs" role="alert">
          {error}
        </span>
      )}
    </div>
  );
}

/** A token or cloud key just issued, which its reveal shows once. */
export type IssuedToken = {
  token: string;
  machineName: string;
  /** The agent whose cloud key it is; null for a person's machine. */
  agentName: string | null;
};

export type TokenRevealProps = {
  /** The plaintext token, or null while there is nothing to show. */
  token: string | null;
  machineName: string;
  /** The agent whose cloud key this is; null or left out for a person's machine. */
  agentName?: string | null;
  onClose: () => void;
};

/**
 * Shows a new recorder token once. Skills keeps only its hash, so no one,
 * admins included, can read it again; a lost token is replaced by a rotation.
 * A person stores it in their own Kagi environment. An agent's cloud key is
 * stored by the admin with the agent's runs instead, so the personal command
 * is left out there.
 */
export function TokenReveal({ token, machineName, agentName = null, onClose }: TokenRevealProps) {
  const t = useTranslations("machines");
  const cloudKey = agentName !== null;
  return (
    <Dialog open={token !== null} onOpenChange={(open: boolean) => !open && onClose()}>
      <DialogContent onInteractOutside={(event) => event.preventDefault()}>
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <KeyRound className="size-5" aria-hidden />
            {cloudKey
              ? t("tokenReveal.keyTitle", { agent: agentName })
              : t("tokenReveal.tokenTitle", { name: machineName })}
          </DialogTitle>
          <DialogDescription>
            {cloudKey
              ? t("tokenReveal.keyDescription", { agent: agentName })
              : t.rich("tokenReveal.tokenDescription", {
                  name: machineName,
                  line: TOKEN_LINE_START,
                  code: (chunks) => <code className="font-mono break-all">{chunks}</code>,
                })}
          </DialogDescription>
        </DialogHeader>
        {token !== null &&
          (cloudKey ? (
            <CopyBlock
              label={t("tokenReveal.key")}
              copyLabel={t("tokenReveal.copyKey")}
              value={token}
            />
          ) : (
            <>
              <CopyBlock
                label={t("tokenReveal.token")}
                copyLabel={t("tokenReveal.copyToken")}
                value={token}
              />
              <CopyBlock
                label={t("tokenReveal.command")}
                copyLabel={t("tokenReveal.copyCommand")}
                value={TOKEN_COMMAND}
              />
            </>
          ))}
        <DialogFooter>
          <Button onClick={onClose}>
            {t(cloudKey ? "tokenReveal.storedKey" : "tokenReveal.storedToken")}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
