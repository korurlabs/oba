"use client";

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

function CopyBlock({ label, value }: { label: string; value: string }) {
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
      setError(null);
    } catch (failure: unknown) {
      console.warn("[machines] Copy to the clipboard failed", failure);
      setError("Copying failed. Select the text and copy it by hand.");
    }
  };
  return (
    <div className="flex flex-col gap-1.5">
      <span className="text-sm font-medium">{label}</span>
      <div className="flex items-start gap-2">
        <code className="bg-muted min-w-0 flex-1 rounded-md px-2 py-1.5 font-mono text-xs break-all select-all">
          {value}
        </code>
        <Button
          variant="outline"
          size="icon-sm"
          onClick={() => void copy()}
          aria-label={`Copy ${label.toLowerCase()}`}
        >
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
 * Shows a new recorder token once. Kaya keeps only its hash, so no one,
 * admins included, can read it again; a lost token is replaced by a rotation.
 * A person stores it in their own Kagi environment. An agent's cloud key is
 * stored by the admin with the agent's runs instead, so the personal command
 * is left out there.
 */
export function TokenReveal({ token, machineName, agentName = null, onClose }: TokenRevealProps) {
  const cloudKey = agentName !== null;
  return (
    <Dialog open={token !== null} onOpenChange={(open: boolean) => !open && onClose()}>
      <DialogContent onInteractOutside={(event) => event.preventDefault()}>
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <KeyRound className="size-5" aria-hidden />
            {cloudKey ? `Cloud key for ${agentName}` : `Machine token for ${machineName}`}
          </DialogTitle>
          {cloudKey ? (
            <DialogDescription>
              Copy it now: Kaya shows this key only once. Store it as a secret of the environment
              that {agentName}&apos;s runs start in, never in a repository or a file. The runs
              record their sessions with it as {agentName}.
            </DialogDescription>
          ) : (
            <DialogDescription>
              Copy it now: Kaya shows this token only once. On {machineName}, run the command in any
              directory, type <code className="font-mono break-all">{TOKEN_LINE_START}</code>, paste
              the token, and press Enter and then Ctrl-D. kagi stores it in your personal Kagi
              environment and reads it from the terminal, so it stays out of your shell history and
              out of the process list.
            </DialogDescription>
          )}
        </DialogHeader>
        {token !== null &&
          (cloudKey ? (
            <CopyBlock label="Key" value={token} />
          ) : (
            <>
              <CopyBlock label="Token" value={token} />
              <CopyBlock label="Command" value={TOKEN_COMMAND} />
            </>
          ))}
        <DialogFooter>
          <Button onClick={onClose}>{cloudKey ? "I stored the key" : "I stored the token"}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
