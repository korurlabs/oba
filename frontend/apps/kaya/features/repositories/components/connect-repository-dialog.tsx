"use client";

import { useState, type FormEvent } from "react";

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
import { describeError } from "@/lib/api/error-text";
import { KayaApiError } from "@/lib/api/errors";
import { firstIssue } from "@/lib/forms";

import { useCreateRepository } from "../hooks/use-repositories";
import { repositoryCreateRequestSchema, type RepositoryCreateResponse } from "../schemas";

/** The refusal when no required pack has an approved version, so there is nothing to release. */
const NOTHING_APPROVED = "KAY_CFG_038";

const NOTHING_APPROVED_TEXT =
  "No required pack has an approved version yet, so the repository would get no release. Mark a pack required and approve a version of it, then connect the repository.";

function refusalText(failure: unknown): string {
  return failure instanceof KayaApiError && failure.code === NOTHING_APPROVED
    ? NOTHING_APPROVED_TEXT
    : describeError(failure);
}

/**
 * An owner connects a repository by its git remote. Kaya builds its first
 * release from the organization's required packs in the same request, and
 * connects nothing when there is no approved version to release (409
 * KAY_CFG_038) or the organization already has the remote (409
 * KAY_VAL_019); the dialog shows the refusal. The open state belongs to the
 * page: the first connect replaces the empty state that holds one of the
 * triggers, and the dialog must outlive it to show the release it built.
 * The page gives it a new `key` each time it opens, so every connect starts
 * from an empty form.
 */
export function ConnectRepositoryDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const create = useCreateRepository();
  const [remoteUrl, setRemoteUrl] = useState("");
  const [name, setName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [connected, setConnected] = useState<RepositoryCreateResponse | null>(null);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const parsed = repositoryCreateRequestSchema.safeParse({ remoteUrl, name });
    if (!parsed.success) {
      setError(firstIssue(parsed.error));
      return;
    }
    setError(null);
    create.mutate(parsed.data, {
      onSuccess: (response) => {
        const data = response.data;
        if (data === null || data === undefined) {
          setError("Kaya connected the repository but sent no release. Reload the page.");
          return;
        }
        setConnected(data);
      },
      onError: (failure: unknown) => setError(refusalText(failure)),
    });
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        {connected !== null ? (
          <div className="flex flex-col gap-4">
            <DialogHeader>
              <DialogTitle>Connect a repository</DialogTitle>
              <DialogDescription>
                Kaya delivers the organization&apos;s required packs to it at once.
              </DialogDescription>
            </DialogHeader>
            <div className="flex flex-col gap-2 text-sm" role="status">
              <p>
                Connected {connected.repository.name}. Release {connected.release.number} delivers{" "}
                {connected.release.fileCount} files.
              </p>
              <p>
                Run <code className="font-mono">oba kaya sync</code> in a checkout of{" "}
                <span className="font-mono break-all">{connected.repository.remoteUrl}</span> to
                deliver it.
              </p>
            </div>
            <DialogFooter>
              <Button type="button" onClick={() => onOpenChange(false)}>
                Close
              </Button>
            </DialogFooter>
          </div>
        ) : (
          <form onSubmit={submit} className="flex flex-col gap-4">
            <DialogHeader>
              <DialogTitle>Connect a repository</DialogTitle>
              <DialogDescription>
                Kaya delivers the organization&apos;s required packs to it at once.
              </DialogDescription>
            </DialogHeader>
            <Field
              label="Remote"
              hint="An HTTPS or SSH git remote, such as git@github.com:owner/name.git."
            >
              <Input
                value={remoteUrl}
                maxLength={500}
                autoFocus
                placeholder="https://github.com/owner/name"
                className="font-mono"
                onChange={(event) => setRemoteUrl(event.target.value)}
              />
            </Field>
            <Field label="Name" hint="Leave empty to use the last part of the remote.">
              <Input
                value={name}
                maxLength={100}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            {error !== null && (
              <p className="text-error text-sm" role="alert">
                {error}
              </p>
            )}
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => onOpenChange(false)}
                disabled={create.isPending}
              >
                Cancel
              </Button>
              <Button type="submit" disabled={create.isPending}>
                Connect
              </Button>
            </DialogFooter>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}
