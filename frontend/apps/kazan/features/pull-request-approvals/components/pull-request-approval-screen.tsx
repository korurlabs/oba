"use client";

import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { ArrowLeft, GitPullRequest } from "lucide-react";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@/components/ui/empty-state";
import { Form } from "@/components/ui/form";
import { TextField } from "@/components/ui/form-fields";
import { PULL_REQUESTS_PATH } from "@/features/chat/lib/chat-route";
import {
  githubPullRequestUrl,
  parsePullRequestReference,
  pullRequestApprovalPath,
  type PullRequestReference,
} from "../lib/pull-request-reference";
import { pullRequestReferenceFormSchema, type PullRequestReferenceFormValues } from "../schemas";
import { PullRequestApprovalPanel } from "./pull-request-approval-panel";

/**
 * The approval screen: a pull request opened by its GitHub URL, and its
 * approval panel. The pull request lives in the URL, so the screen can be
 * linked from a share card and reloaded.
 */
export function PullRequestApprovalScreen({ reference }: { reference: PullRequestReference | null }) {
  const t = useTranslations("pullRequestApprovals");
  return (
    <div className="flex h-full flex-col">
      <div className="border-border bg-card flex items-center gap-2 border-b px-4 py-2 lg:px-6">
        <Button variant="ghost" size="sm" className="-ml-2 gap-1.5" asChild>
          <Link href={PULL_REQUESTS_PATH} aria-label={t("backToChannel")}>
            <ArrowLeft className="h-4 w-4" />
            <span className="hidden sm:inline">{t("backToChannel")}</span>
          </Link>
        </Button>
        <h1 className="text-foreground truncate text-sm font-semibold">{t("title")}</h1>
      </div>

      <div className="flex-1 overflow-auto">
        <div className="mx-auto flex w-full max-w-3xl flex-col gap-4 p-4 lg:p-6">
          <p className="text-muted-foreground text-sm">{t("intro")}</p>
          <PullRequestReferenceForm key={reference ? referenceKey(reference) : "none"} reference={reference} />
          {reference ? (
            <PullRequestApprovalPanel key={referenceKey(reference)} {...reference} />
          ) : (
            <EmptyState Icon={GitPullRequest} title={t("empty.title")} description={t("empty.description")} />
          )}
        </div>
      </div>
    </div>
  );
}

/** Opens another pull request by its GitHub URL or `owner/name#42`. */
function PullRequestReferenceForm({ reference }: { reference: PullRequestReference | null }) {
  const t = useTranslations("pullRequestApprovals.open");
  const router = useRouter();
  const form = useForm<PullRequestReferenceFormValues>({
    resolver: zodResolver(pullRequestReferenceFormSchema),
    defaultValues: { reference: reference ? githubPullRequestUrl(reference) : "" },
  });

  const handleSubmit = form.handleSubmit((values) => {
    const parsed = parsePullRequestReference(values.reference);
    if (!parsed) {
      throw new Error("A pull request reference passed the form schema but could not be parsed");
    }
    router.push(pullRequestApprovalPath(parsed));
  });

  return (
    <Form {...form}>
      <form onSubmit={handleSubmit} className="flex flex-col gap-2 sm:flex-row sm:items-start" noValidate>
        <div className="min-w-0 flex-1">
          <TextField
            control={form.control}
            name="reference"
            label={t("label")}
            placeholder={t("placeholder")}
            description={t("description")}
            inputMode="url"
            autoComplete="off"
            spellCheck={false}
          />
        </div>
        {/* Level with the input: the label row above it is 1.75rem high. */}
        <Button type="submit" variant="secondary" className="sm:mt-7">
          {t("submit")}
        </Button>
      </form>
    </Form>
  );
}

function referenceKey(reference: PullRequestReference): string {
  return `${reference.repository}#${reference.number}`;
}
