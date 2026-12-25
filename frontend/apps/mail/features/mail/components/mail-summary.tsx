"use client";

import { Sparkles } from "lucide-react";
import { useTranslations } from "next-intl";
import { appUrl } from "@oba/shared/constants/apps";
import type { Mail } from "../schemas";

/**
 * What the mail wants in one or two sentences, with the records it is about.
 * It says that AI wrote it, so the reader knows to check the mail itself.
 */
export function MailSummary({ summary }: { summary: NonNullable<Mail["summary"]> }) {
  const t = useTranslations("mail");
  return (
    <section
      aria-labelledby="mail-summary-title"
      className="bg-summary mt-4 rounded-[14px] px-[18px] pt-[13px] pb-3.5"
    >
      <h3
        id="mail-summary-title"
        className="text-link flex items-center gap-2 text-[13px] font-medium"
      >
        <Sparkles aria-hidden className="size-[15px]" />
        {t("summary")}
      </h3>
      <p className="mt-1 max-w-[670px] text-[15px] leading-[1.55]">{summary.text}</p>
      {summary.links.length > 0 && (
        <ul className="mt-2 flex flex-wrap gap-x-4 gap-y-1.5">
          {summary.links.map(({ label, app }) => (
            <li key={label}>
              <a
                href={appUrl(app)}
                className="text-link text-[13px] underline underline-offset-[3px]"
              >
                {label}
              </a>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
