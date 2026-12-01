"use client";

import { useId, useState, type FormEvent } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, ExternalLink, Loader2 } from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { InlineAlert } from "@/components/ui/inline-alert";
import { usePullRequestApprovalView } from "@/features/pull-request-approvals/hooks/use-pull-request-approvals";
import { SHORT_SHA_LENGTH } from "@/features/pull-request-approvals/schemas";
import { useSendAgentReview } from "../hooks/use-agent-work";
import { agentConfigCommentsFirst, reviewCommentKey, reviewSendRequest } from "../lib/agent-work-state";
import {
  REVIEW_COMMENT_SELECTION_MAX,
  type AgentPullRequestResponse,
  type AgentReviewCommentResponse,
  type AgentReviewSendCommentRequest,
} from "../schemas";
import { AgentWorkError } from "./agent-work-error";

export interface SendReviewDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  boardId: string;
  ticketId: string;
  pullRequest: AgentPullRequestResponse;
  comments: AgentReviewCommentResponse[];
  /** No GitHub connection, or GitHub could not be read: the list is empty, not partial. */
  commentsUnavailable: boolean;
}

/**
 * Sends the counting review comments the reader keeps selected to the agent.
 * The agent configuration the pull request changes comes first, read from the
 * same approval view the panel embeds, so the reader sees what would steer
 * the agent before choosing what to send. A held run's paths are among them,
 * and the send names the held head of the same read, so it releases the run
 * only on the head whose paths the reader saw.
 */
export function SendReviewDialog({
  open,
  onOpenChange,
  boardId,
  ticketId,
  pullRequest,
  comments,
  commentsUnavailable,
}: SendReviewDialogProps) {
  const t = useTranslations("agentWork");
  const send = useSendAgentReview(boardId, ticketId);
  const approvalView = usePullRequestApprovalView(
    open ? pullRequest.repositoryFullName : undefined,
    open ? pullRequest.number : undefined,
  );
  const view = approvalView.data;
  const agentConfigPaths = [...new Set([...pullRequest.heldPaths, ...(view?.warnings ?? [])])].sort();
  // Without a complete list of changed files the reader must check the diff.
  const agentConfigUnknown = approvalView.isError || (view !== undefined && !view.changedFilesComplete);

  const close = () => {
    send.reset();
    onOpenChange(false);
  };

  return (
    <Dialog open={open} onOpenChange={(next) => !next && !send.isPending && close()}>
      <DialogContent className="sm:max-w-[640px]">
        <DialogHeader>
          <DialogTitle>{t("review.title")}</DialogTitle>
          <DialogDescription>{t("review.description")}</DialogDescription>
        </DialogHeader>
        {open && (
          <SendReviewForm
            comments={comments}
            agentConfigPaths={agentConfigPaths}
            agentConfigUnknown={agentConfigUnknown}
            commentsUnavailable={commentsUnavailable}
            hold={pullRequest}
            isPending={send.isPending}
            error={send.isError ? send.error : null}
            onCancel={close}
            onSubmit={(selected) => send.mutate(reviewSendRequest(selected, pullRequest), { onSuccess: close })}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

export interface SendReviewFormProps {
  comments: AgentReviewCommentResponse[];
  /** Changed agent configuration paths, shown first and sorted first. */
  agentConfigPaths: string[];
  agentConfigUnknown: boolean;
  /** No GitHub connection, or GitHub could not be read: the list is empty, not partial. */
  commentsUnavailable: boolean;
  /**
   * The pull request's hold in the read the dialog shows. A send releases a
   * held run, so the reader learns before sending on which commit the agent
   * then works.
   */
  hold: Pick<AgentPullRequestResponse, "heldRunKind" | "heldHeadSha">;
  isPending: boolean;
  error: Error | null;
  onCancel: () => void;
  /** The selected comments in the order shown, each named by its kind and ID. */
  onSubmit: (comments: AgentReviewSendCommentRequest[]) => void;
}

/**
 * The comment list of "send review": every comment starts selected, a
 * comment whose author may be an agent says so, and the reader deselects what
 * the agent should not act on. Comment bodies and paths come from GitHub and
 * render as text.
 */
export function SendReviewForm({
  comments,
  agentConfigPaths,
  agentConfigUnknown,
  commentsUnavailable,
  hold,
  isPending,
  error,
  onCancel,
  onSubmit,
}: SendReviewFormProps) {
  const t = useTranslations("agentWork");
  const idPrefix = useId();
  // Keyed by reviewCommentKey, because an ID is unique only within its kind.
  const [deselected, setDeselected] = useState<ReadonlySet<string>>(new Set());
  const ordered = agentConfigCommentsFirst(comments, new Set(agentConfigPaths));
  const selected = ordered
    .filter((comment) => !deselected.has(reviewCommentKey(comment)))
    .map(({ kind, id }) => ({ kind, id }));
  const tooMany = selected.length > REVIEW_COMMENT_SELECTION_MAX;
  const canSend = selected.length > 0 && !tooMany && !isPending;

  const toggle = (key: string, checked: boolean) =>
    setDeselected((current) => {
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
        <InlineAlert
          variant="warning"
          className="items-start"
          icon={<AlertTriangle />}
          description={
            <div className="space-y-1.5">
              <p className="text-foreground font-medium">{t("review.agentConfigTitle")}</p>
              <ul aria-label={t("review.agentConfigTitle")} className="text-foreground space-y-0.5 font-mono text-xs">
                {agentConfigPaths.map((path) => (
                  <li key={path} className="break-all">
                    {path}
                  </li>
                ))}
              </ul>
            </div>
          }
        />
      )}
      {agentConfigUnknown && (
        <InlineAlert variant="warning" icon={<AlertTriangle />} description={t("review.agentConfigUnknown")} />
      )}
      {/* A missing GitHub connection is a state of the organization, not a failure, so it reads as plain text. */}
      {ordered.length === 0 ? (
        <p className="text-muted-foreground text-sm">
          {commentsUnavailable ? t("review.unavailable") : t("review.empty")}
        </p>
      ) : (
        <>
          <p className="text-muted-foreground text-xs">
            {t("review.selected", { count: selected.length, total: ordered.length })}
          </p>
          <ul className="divide-border border-border max-h-80 divide-y overflow-y-auto border">
            {ordered.map((comment) => {
              const key = reviewCommentKey(comment);
              const checkboxId = `${idPrefix}-${key}`;
              return (
                <li key={key} className="flex gap-3 px-3 py-2">
                  <Checkbox
                    id={checkboxId}
                    checked={!deselected.has(key)}
                    onCheckedChange={(checked) => toggle(key, checked === true)}
                    disabled={isPending}
                    className="mt-0.5"
                  />
                  <label htmlFor={checkboxId} className="min-w-0 flex-1 space-y-1">
                    <span className="flex flex-wrap items-center gap-2 text-xs">
                      <span className="text-foreground font-medium">
                        {comment.authorLogin ?? t("review.deletedAuthor")}
                      </span>
                      {comment.agentPossible && <Badge variant="outline">{t("review.agentPossible")}</Badge>}
                      {comment.path && (
                        <code className="text-muted-foreground font-mono break-all">
                          {comment.line === null ? comment.path : `${comment.path}:${comment.line}`}
                        </code>
                      )}
                      {/^https:\/\//.test(comment.url) && (
                        <a
                          href={comment.url}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="text-primary inline-flex items-center"
                          aria-label={t("pullRequest.open")}
                        >
                          <ExternalLink className="h-3 w-3" aria-hidden />
                        </a>
                      )}
                    </span>
                    {comment.body === null ? (
                      <span className="text-muted-foreground block text-sm italic">{t("review.noText")}</span>
                    ) : (
                      <span className="text-foreground block text-sm break-words whitespace-pre-wrap">
                        {comment.body}
                      </span>
                    )}
                  </label>
                </li>
              );
            })}
          </ul>
        </>
      )}

      {tooMany && (
        <p className="text-destructive text-sm">{t("review.tooMany", { max: REVIEW_COMMENT_SELECTION_MAX })}</p>
      )}
      {error && <AgentWorkError error={error} action="sendReview" title={t("review.failed")} />}
      {/* A hold whose head GitHub never named has no file list yet; the released run reads it before it starts. */}
      {hold.heldRunKind !== null && (
        <p className="text-foreground text-sm">
          {hold.heldHeadSha === null
            ? t("review.releaseHeldNoHead")
            : t("review.releaseHeld", { sha: hold.heldHeadSha.slice(0, SHORT_SHA_LENGTH) })}
        </p>
      )}

      <DialogFooter>
        <Button type="button" variant="ghost" onClick={onCancel} disabled={isPending}>
          {t("review.cancel")}
        </Button>
        <Button type="submit" disabled={!canSend}>
          {isPending ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
          {t("review.send", { count: selected.length })}
        </Button>
      </DialogFooter>
    </form>
  );
}
