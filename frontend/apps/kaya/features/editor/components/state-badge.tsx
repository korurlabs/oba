import Link from "next/link";
import { useTranslations } from "next-intl";

import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Badge } from "@oba/ui/sky/badge";
import { dateTimeText } from "@/lib/format-time";
import { memberName } from "@/lib/identity/member-name";

import { stateBadge, type DocumentState } from "./document-state";

/** The document's state in its header. */
export function StateBadge({ state }: { state: DocumentState }) {
  const t = useTranslations("editor.state");
  const { label, variant } = stateBadge(t, state);
  return <Badge variant={variant}>{label}</Badge>;
}

/**
 * What a state says beyond its badge: the reviewer's comment on a change sent
 * back, and for a file in review since when and where the change is.
 */
export function StateNote({
  state,
  memberNames,
}: {
  state: DocumentState;
  memberNames: ReadonlyMap<string, string>;
}) {
  const t = useTranslations("editor.state");
  const tMember = useTranslations("memberName");
  const tTime = useTranslations("time");
  if (state.kind === "CHANGES_REQUESTED") {
    const review = state.review;
    return (
      <Alert>
        <AlertTitle>{t("changesRequested")}</AlertTitle>
        <AlertDescription>
          {review ? (
            <>
              <p>
                {t("sentBack", {
                  name: memberName(tMember, review.reviewerId, memberNames),
                  date: dateTimeText(tTime, review.createdAt),
                })}
              </p>
              {review.comment && (
                <p className="text-foreground break-words whitespace-pre-wrap">{review.comment}</p>
              )}
            </>
          ) : (
            <p>{t("sentBackUnnamed")}</p>
          )}
        </AlertDescription>
      </Alert>
    );
  }
  if (state.kind === "IN_REVIEW") {
    const { entry } = state;
    return (
      <Alert>
        <AlertTitle>
          {t("inReviewSince", {
            date: dateTimeText(tTime, entry.submittedAt),
            number: entry.number,
          })}
        </AlertTitle>
        <AlertDescription>
          <p>
            {t("inReviewNote")}{" "}
            <Link
              href={`/changes/${encodeURIComponent(entry.versionId)}`}
              className="text-foreground underline underline-offset-2"
            >
              {t("openTheChange")}
            </Link>
          </p>
        </AlertDescription>
      </Alert>
    );
  }
  return null;
}
