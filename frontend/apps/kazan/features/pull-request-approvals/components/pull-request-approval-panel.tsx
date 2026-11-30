"use client";

import { useId, useState, type ReactNode } from "react";
import { useFormatter, useTranslations } from "next-intl";
import { AlertCircle, AlertTriangle, ExternalLink, Loader2, Lock, ShieldCheck } from "lucide-react";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { TicketKeyLink } from "@/features/tickets/components/ticket-key-link";
import { useApprovePullRequest, usePullRequestApprovalView } from "../hooks/use-pull-request-approvals";
import {
  pullRequestApprovalErrorMessage,
  type PullRequestApprovalErrorMessage,
} from "../lib/pull-request-approval-errors";
import { githubPullRequestUrl, type PullRequestReference } from "../lib/pull-request-reference";
import {
  PullRequestApprovalRefusal,
  SHORT_SHA_LENGTH,
  type PullRequestApprovalResponse,
  type PullRequestApprovalViewResponse,
} from "../schemas";

/**
 * The human approval of one pull request: who opened it, pushed to it and
 * authored its commits, the agent configuration it changes, the approval of
 * its current head, and Approve. Approve is offered only when the server says
 * the reader may approve; otherwise the reason takes its place. Every text
 * from GitHub renders as plain text.
 *
 * Approve binds to the head the reader has seen. When a re-read brings a
 * new head, the details give way to a notice until the reader asks to see
 * the new head, so a push never turns Approve into an approval of commits
 * nobody looked at.
 *
 * It reads the view on its own, so it can sit on the approval screen or
 * inside another panel. Give it a `key` of the pull request, so a switch to
 * another pull request starts without the previous one's refusal or head.
 */
export function PullRequestApprovalPanel({ repository, number }: PullRequestReference) {
  const t = useTranslations("pullRequestApprovals");
  const headingId = useId();
  const viewQuery = usePullRequestApprovalView(repository, number);
  const view = viewQuery.data;
  // The server answers with the repository as its approval list spells it.
  const shownRepository = view?.repositoryFullName ?? repository;
  // Kept here rather than in the details: a failed re-read replaces the
  // details with its error, and Retry must not adopt a new head unseen.
  const [reviewedHeadSha, setReviewedHeadSha] = useState(view?.headSha);
  if (view && reviewedHeadSha === undefined) {
    setReviewedHeadSha(view.headSha);
  }

  let body: ReactNode;
  if (viewQuery.isError) {
    body = (
      <ViewLoadError
        error={viewQuery.error}
        repository={repository}
        isFetching={viewQuery.isFetching}
        onRetry={() => void viewQuery.refetch()}
      />
    );
  } else if (!view) {
    body = (
      <div className="flex items-center gap-2 py-2">
        <Loader2 className="text-muted-foreground h-4 w-4 animate-spin" aria-hidden />
        <span className="text-muted-foreground text-sm">{t("loading")}</span>
      </div>
    );
  } else {
    body = (
      <ApprovalDetails
        view={view}
        reference={{ repository, number }}
        reviewedHeadSha={reviewedHeadSha ?? view.headSha}
        onShowHead={setReviewedHeadSha}
      />
    );
  }

  return (
    <section aria-labelledby={headingId} className="border-border bg-card border">
      <header className="border-border flex flex-wrap items-center gap-x-3 gap-y-1 border-b px-4 py-3">
        <h2 id={headingId} className="text-foreground text-sm font-semibold break-all">
          {shownRepository} #{number}
        </h2>
        <a
          href={githubPullRequestUrl({ repository: shownRepository, number })}
          target="_blank"
          rel="noopener noreferrer"
          className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
        >
          {t("openInGithub")}
          <ExternalLink className="h-3 w-3" aria-hidden />
        </a>
      </header>
      <div className="space-y-4 px-4 py-4">{body}</div>
    </section>
  );
}

function ApprovalDetails({
  view,
  reference,
  reviewedHeadSha,
  onShowHead,
}: {
  view: PullRequestApprovalViewResponse;
  reference: PullRequestReference;
  /** The head the reader has seen; Approve sends it, whatever the view holds now. */
  reviewedHeadSha: string;
  onShowHead: (headSha: string) => void;
}) {
  const t = useTranslations("pullRequestApprovals");
  const approve = useApprovePullRequest();
  const errorText = useApprovalErrorText();
  const headSha = shortSha(view.headSha);

  // The request names the pull request as the view's key does, so success
  // and failure refresh this view; the server compares the name ignoring case.
  const onApprove = () =>
    approve.mutate({ repository: reference.repository, number: reference.number, headSha: reviewedHeadSha });

  const approveError = approve.isError ? (
    <InlineAlert
      variant="danger"
      className="items-start"
      icon={<AlertCircle />}
      description={
        <div className="space-y-1">
          <p className="text-foreground font-medium">{t("errors.approveFailed")}</p>
          <p>
            {errorText(pullRequestApprovalErrorMessage(approve.error, "approve", reference.repository), approve.error)}
          </p>
        </div>
      }
    />
  ) : null;

  if (view.headSha !== reviewedHeadSha) {
    // The failed approval was of the old head, so its error leaves with it.
    const showNewHead = () => {
      approve.reset();
      onShowHead(view.headSha);
    };
    return (
      <>
        <HeadChangedNotice reviewedHeadSha={reviewedHeadSha} headSha={view.headSha} onShow={showNewHead} />
        {approveError}
      </>
    );
  }

  return (
    <>
      <dl className="grid gap-x-4 gap-y-2 text-sm sm:grid-cols-[9rem_minmax(0,1fr)]">
        <Fact label={t("headCommit")}>
          <code className="text-foreground font-mono text-xs" title={view.headSha}>
            {headSha}
          </code>
        </Fact>
        {view.linkedTicketKey && (
          <Fact label={t("linkedTicket")}>
            <TicketKeyLink
              ticketKey={view.linkedTicketKey}
              className="text-primary font-mono text-xs font-semibold hover:underline"
            >
              {view.linkedTicketKey}
            </TicketKeyLink>
          </Fact>
        )}
        <Fact label={t("author")}>
          <LoginList label={t("author")} logins={[view.authorLogin]} empty="" />
        </Fact>
        <Fact label={t("pushers")}>
          <LoginList label={t("pushers")} logins={view.pusherLogins} empty={t("noPushers")} />
        </Fact>
        <Fact label={t("commitAuthors")}>
          <LoginList label={t("commitAuthors")} logins={view.commitAuthorLogins} empty={t("noCommitAuthors")} />
        </Fact>
        <Fact label={t("approval.label")}>
          <ApprovalState approval={view.approval} />
        </Fact>
      </dl>

      {view.warnings.length > 0 && (
        <InlineAlert
          variant="warning"
          className="items-start"
          icon={<AlertTriangle />}
          description={
            <div className="space-y-1.5">
              <p className="text-foreground font-medium">{t("warnings.title")}</p>
              <ul aria-label={t("warnings.title")} className="text-foreground space-y-0.5 font-mono text-xs">
                {view.warnings.map((path) => (
                  <li key={path} className="break-all">
                    {path}
                  </li>
                ))}
              </ul>
            </div>
          }
        />
      )}
      {!view.changedFilesComplete && (
        <InlineAlert
          variant="warning"
          className="items-start"
          icon={<AlertTriangle />}
          description={t("warnings.changedFilesIncomplete")}
        />
      )}

      <div className="border-border space-y-3 border-t pt-4">
        {view.canApprove ? (
          <div className="flex flex-wrap items-center gap-3">
            <Button className="gap-1.5" disabled={approve.isPending} onClick={onApprove}>
              {approve.isPending ? (
                <Loader2 className="h-4 w-4 animate-spin" aria-hidden />
              ) : (
                <ShieldCheck className="h-4 w-4" aria-hidden />
              )}
              {t("approve")}
            </Button>
            <p className="text-muted-foreground text-xs">{t("headNote", { headSha })}</p>
          </div>
        ) : (
          <RefusalNotice reason={view.reason} />
        )}
        {approveError}
      </div>
    </>
  );
}

/**
 * In place of the details and Approve once a re-read brought a head the
 * reader has not seen. The new head's people and warnings appear only when
 * the reader asks for them, together with Approve for that head.
 */
function HeadChangedNotice({
  reviewedHeadSha,
  headSha,
  onShow,
}: {
  reviewedHeadSha: string;
  headSha: string;
  onShow: () => void;
}) {
  const t = useTranslations("pullRequestApprovals.headChanged");
  return (
    <InlineAlert
      variant="warning"
      className="items-start"
      icon={<AlertTriangle />}
      description={
        <div className="flex flex-col items-start gap-2">
          <p className="text-foreground font-medium">{t("title")}</p>
          <p>{t("description", { reviewedHeadSha: shortSha(reviewedHeadSha), headSha: shortSha(headSha) })}</p>
          <Button variant="outline" size="sm" onClick={onShow}>
            {t("show")}
          </Button>
        </div>
      }
    />
  );
}

/** Why the reader may not approve, where Approve would be. */
function RefusalNotice({ reason }: { reason: PullRequestApprovalRefusal | null }) {
  const t = useTranslations("pullRequestApprovals");
  if (reason === PullRequestApprovalRefusal.ALREADY_APPROVED) {
    return (
      <InlineAlert variant="success" icon={<ShieldCheck />} description={t("reasons.ALREADY_APPROVED")} />
    );
  }
  return (
    <InlineAlert
      variant="info"
      className="items-start"
      icon={<Lock />}
      description={
        <div className="space-y-1">
          <p className="text-foreground font-medium">{t("cannotApprove")}</p>
          {reason && <p>{t(`reasons.${reason}`)}</p>}
        </div>
      }
    />
  );
}

/**
 * The approval of the current head. One GitHub has not confirmed is
 * pending: it does not count, and the next approval completes it.
 */
function ApprovalState({ approval }: { approval: PullRequestApprovalResponse | null }) {
  const t = useTranslations("pullRequestApprovals.approval");
  const format = useFormatter();
  if (!approval) {
    return <span className="text-muted-foreground">{t("none")}</span>;
  }
  if (approval.checkRunId === null) {
    return <span className="text-muted-foreground">{t("pending")}</span>;
  }
  const name =
    [approval.approvedByFirstName, approval.approvedByLastName].filter(Boolean).join(" ") || t("unknownApprover");
  const date = format.dateTime(new Date(approval.approvedAt), { dateStyle: "medium", timeStyle: "short" });
  return (
    <span className="text-foreground inline-flex items-center gap-1.5">
      <ShieldCheck className="text-primary h-4 w-4 shrink-0" aria-hidden />
      {t("approved", { name, date })}
    </span>
  );
}

function ViewLoadError({
  error,
  repository,
  isFetching,
  onRetry,
}: {
  error: Error;
  repository: string;
  isFetching: boolean;
  onRetry: () => void;
}) {
  const t = useTranslations("pullRequestApprovals");
  const errorText = useApprovalErrorText();
  return (
    <div className="flex flex-col items-start gap-3">
      <InlineAlert
        variant="danger"
        className="w-full items-start"
        icon={<AlertCircle />}
        description={
          <div className="space-y-1">
            <p className="text-foreground font-medium">{t("loadError")}</p>
            <p>{errorText(pullRequestApprovalErrorMessage(error, "view", repository), error)}</p>
          </div>
        }
      />
      <Button variant="outline" size="sm" disabled={isFetching} onClick={onRetry}>
        {isFetching && <Loader2 className="mr-2 h-4 w-4 animate-spin" aria-hidden />}
        {t("retry")}
      </Button>
    </div>
  );
}

/** The words of a refusal this screen explains; any other failure keeps the server's message. */
function useApprovalErrorText() {
  const t = useTranslations("pullRequestApprovals");
  return (message: PullRequestApprovalErrorMessage | null, error: Error): string => {
    if (!message) return error.message;
    return "values" in message ? t(message.key, message.values) : t(message.key);
  };
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-muted-foreground text-xs font-medium sm:pt-0.5">{label}</dt>
      <dd className="min-w-0">{children}</dd>
    </>
  );
}

/** GitHub logins as outline chips, in the order the server gives them. */
function LoginList({ label, logins, empty }: { label: string; logins: string[]; empty: string }) {
  if (logins.length === 0) {
    return <span className="text-muted-foreground text-xs">{empty}</span>;
  }
  return (
    <ul aria-label={label} className="flex flex-wrap items-center gap-1.5">
      {logins.map((login) => (
        <li key={login}>
          <span className="border-border bg-background text-foreground inline-flex max-w-60 items-center border px-2 py-0.5 font-mono text-[11px] font-medium">
            <span className="truncate">{login}</span>
          </span>
        </li>
      ))}
    </ul>
  );
}

function shortSha(sha: string): string {
  return sha.slice(0, SHORT_SHA_LENGTH);
}
