"use client";

import { useId, useState, type FormEvent } from "react";
import { ExternalLink } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";

import { useSendAgentReview } from "../hooks/use-agent-runs";
import {
  agentConfigCommentsFirst,
  reviewCommentKey,
  reviewSendRequest,
  reviewSentText,
  safeHttpsUrl,
} from "../lib/agent-run-state";
import {
  REVIEW_COMMENT_SELECTION_MAX,
  SHORT_SHA_LENGTH,
  type AgentPullRequestResponse,
  type AgentReviewCommentResponse,
  type AgentReviewSendCommentRequest,
} from "../schemas";
import { AgentRunError } from "./agent-run-error";

export type SendReviewDialogProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  boardId: string;
  ticketId: string;
  pullRequest: AgentPullRequestResponse;
  comments: readonly AgentReviewCommentResponse[];
  /** No GitHub connection, or GitHub could not be read: the list is empty, not partial. */
  commentsUnavailable: boolean;
  /** Runs after the review was sent, with the words for what happens next. */
  onSent: (text: string) => void;
};

/**
 * Sends the counting review comments the reader keeps selected to the agent.
 * The paths that hold a run come first, so the reader sees what would steer
 * the agent before choosing what to send, and the send names the held head
 * of the same read, so it releases the run only on the head whose paths the
 * reader saw.
 */
export function SendReviewDialog({
  open,
  onOpenChange,
  boardId,
  ticketId,
  pullRequest,
  comments,
  commentsUnavailable,
  onSent,
}: SendReviewDialogProps) {
  const send = useSendAgentReview(boardId, ticketId);
  const agentConfigPaths = [...new Set(pullRequest.heldPaths)].sort();

  const close = () => {
    send.reset();
    onOpenChange(false);
  };

  return (
    <Dialog open={open} onOpenChange={(next: boolean) => !next && !send.isPending && close()}>
      <DialogContent className="sm:max-w-[640px]">
        <DialogHeader>
          <DialogTitle>Send review to agent</DialogTitle>
          <DialogDescription>The agent fixes the comments you leave selected.</DialogDescription>
        </DialogHeader>
        {open && (
          <SendReviewForm
            comments={comments}
            agentConfigPaths={agentConfigPaths}
            commentsUnavailable={commentsUnavailable}
            hold={pullRequest}
            isPending={send.isPending}
            error={send.isError ? send.error : null}
            onCancel={close}
            onSubmit={(selected: AgentReviewSendCommentRequest[]) =>
              send.mutate(reviewSendRequest(selected, pullRequest), {
                onSuccess: (response) => {
                  onSent(reviewSentText(response.data));
                  close();
                },
              })
            }
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

export type SendReviewFormProps = {
  comments: readonly AgentReviewCommentResponse[];
  /** Agent configuration paths the pull request changes, shown and sorted first. */
  agentConfigPaths: readonly string[];
  /** No GitHub connection, or GitHub could not be read: the list is empty, not partial. */
  commentsUnavailable: boolean;
  /**
   * The pull request's hold in the read the dialog shows. A send releases a
   * held run, so the reader learns before sending on which commit the agent
   * then works.
   */
  hold: Pick<AgentPullRequestResponse, "heldRunKind" | "heldHeadSha">;
  isPending: boolean;
  error: unknown;
  onCancel: () => void;
  /** The selected comments in the order shown, each named by its kind and id. */
  onSubmit: (comments: AgentReviewSendCommentRequest[]) => void;
};

/**
 * The comment list of "send review": every comment starts selected, a
 * comment whose author may be an agent says so, and the reader deselects what
 * the agent should not act on. Comment bodies and paths come from GitHub and
 * render as text.
 */
export function SendReviewForm({
  comments,
  agentConfigPaths,
  commentsUnavailable,
  hold,
  isPending,
  error,
  onCancel,
  onSubmit,
}: SendReviewFormProps) {
  const idPrefix = useId();
  // Keyed by reviewCommentKey, because an id is unique only within its kind.
  const [deselected, setDeselected] = useState<ReadonlySet<string>>(new Set());
  const ordered = agentConfigCommentsFirst(comments, new Set(agentConfigPaths));
  const selected = ordered
    .filter((comment: AgentReviewCommentResponse) => !deselected.has(reviewCommentKey(comment)))
    .map(({ kind, id }: AgentReviewCommentResponse) => ({ kind, id }));
  const tooMany = selected.length > REVIEW_COMMENT_SELECTION_MAX;
  const canSend = selected.length > 0 && !tooMany && !isPending;

  const toggle = (key: string, checked: boolean) =>
    setDeselected((current: ReadonlySet<string>) => {
      const next = new Set(current);
      if (checked) next.delete(key);
      else next.add(key);
      return next;
    });

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (canSend) onSubmit(selected);
  };

  return (
    <form className="flex flex-col gap-4" onSubmit={handleSubmit} noValidate>
      {agentConfigPaths.length > 0 && (
        <Alert>
          <AlertTitle>This pull request changes agent configuration</AlertTitle>
          <AlertDescription>
            <ul
              aria-label="Changed agent configuration"
              className="flex flex-col gap-0.5 font-mono text-xs"
            >
              {agentConfigPaths.map((path: string) => (
                <li key={path} className="break-all">
                  {path}
                </li>
              ))}
            </ul>
          </AlertDescription>
        </Alert>
      )}
      {/* A missing GitHub connection is a state of the organization, not a failure, so it reads as plain text. */}
      {ordered.length === 0 ? (
        <p className="text-muted-foreground text-sm">
          {commentsUnavailable
            ? "Review comments cannot be shown: GitHub is not connected for this organization, or it could not be read just now."
            : "No review comments count toward a fix yet."}
        </p>
      ) : (
        <>
          <p className="text-muted-foreground text-xs">
            {selected.length} of {ordered.length} selected
          </p>
          <ul className="max-h-80 divide-y overflow-y-auto rounded-md border">
            {ordered.map((comment: AgentReviewCommentResponse) => {
              const key = reviewCommentKey(comment);
              const checkboxId = `${idPrefix}-${key}`;
              const url = safeHttpsUrl(comment.url);
              return (
                <li key={key} className="flex gap-3 px-3 py-2">
                  <input
                    id={checkboxId}
                    type="checkbox"
                    checked={!deselected.has(key)}
                    onChange={(event) => toggle(key, event.target.checked)}
                    disabled={isPending}
                    className="mt-1"
                  />
                  <div className="flex min-w-0 flex-1 flex-col gap-1">
                    <label
                      htmlFor={checkboxId}
                      className="flex flex-wrap items-center gap-2 text-xs"
                    >
                      <span className="font-medium">
                        {comment.authorLogin ?? "Deleted account"}
                      </span>
                      {comment.agentPossible && (
                        <Badge variant="outline">Possibly written by an agent</Badge>
                      )}
                      {comment.path && (
                        <code className="text-muted-foreground font-mono break-all">
                          {comment.line == null ? comment.path : `${comment.path}:${comment.line}`}
                        </code>
                      )}
                    </label>
                    {comment.body == null ? (
                      <span className="text-muted-foreground text-sm italic">
                        Review without text
                      </span>
                    ) : (
                      <span className="text-sm break-words whitespace-pre-wrap">
                        {comment.body}
                      </span>
                    )}
                    {url !== null && (
                      <a
                        href={url}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="text-primary inline-flex w-fit items-center gap-1 text-xs hover:underline"
                      >
                        Open on GitHub
                        <ExternalLink className="size-3" aria-hidden />
                      </a>
                    )}
                  </div>
                </li>
              );
            })}
          </ul>
        </>
      )}
      {tooMany && (
        <p className="text-error text-sm">
          Select at most {REVIEW_COMMENT_SELECTION_MAX} comments.
        </p>
      )}
      {error !== null && <AgentRunError error={error} title="The review was not sent." />}
      {/* A hold whose head GitHub never named has no file list yet; the released run reads it before it starts. */}
      {hold.heldRunKind && (
        <p className="text-sm">
          {hold.heldHeadSha
            ? `Sending releases the held run, and the agent then works on commit ${hold.heldHeadSha.slice(0, SHORT_SHA_LENGTH)}.`
            : "Sending releases the held run. The list of changed files could not be read, so the agent's run reads it again before it starts."}
        </p>
      )}
      <DialogFooter>
        <Button type="button" variant="ghost" onClick={onCancel} disabled={isPending}>
          Cancel
        </Button>
        <Button type="submit" disabled={!canSend}>
          {selected.length === 1 ? "Send 1 comment" : `Send ${selected.length} comments`}
        </Button>
      </DialogFooter>
    </form>
  );
}
