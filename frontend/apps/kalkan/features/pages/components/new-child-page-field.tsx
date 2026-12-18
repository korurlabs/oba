"use client";

import { useState, type FormEvent, type KeyboardEvent } from "react";
import { useLocale, useTranslations } from "next-intl";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { OPS_GRID_HIGHLIGHT, OPS_GRID_SURFACE } from "@oba/ui/components/ops-grid";
import { Input } from "@oba/ui/sky/field";
import { pageEditHref } from "@/lib/routes";
import { cn } from "@/lib/utils";
import { useCreatePage } from "../hooks/use-pages";
import { contentLocaleOf } from "../lib/page-tree";
import type { PageCreateRequest } from "../schemas";
import { createChildPageNameSchema, uniqueChildSlug } from "../schemas/page-form";

/**
 * Root slugs the web app's own routes use, compared without regard to case.
 * The server refuses a root page with one, as it could never be opened, so a
 * new space steps around them the way it steps around a taken slug.
 */
export const RESERVED_ROOT_SLUGS: readonly string[] = ["api", "onboarding", "invitations"];

export type NewChildPageFieldProps<Parent extends string | null> = {
  /** The page the new page goes under; null makes the new page a root, a space. */
  parentId: Parent;
  /**
   * The slugs the parent's children already hold, or for a space the slugs of
   * the existing roots, so the new slug avoids them.
   */
  siblingSlugs: readonly string[];
  /** Closes the field without creating a page: Escape, or Enter on an empty name. */
  onCancel: () => void;
  /** Closes the field once the page exists, with the id of the page it went under. */
  onCreated: (parentId: Parent) => void;
};

export function NewChildPageField<Parent extends string | null>({
  parentId,
  siblingSlugs,
  onCancel,
  onCreated,
}: NewChildPageFieldProps<Parent>) {
  const t = useTranslations("sidebar");
  const locale = useLocale();
  const router = useRouter();
  const createPage = useCreatePage();
  const [name, setName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const isPending = createPage.isPending;
  const isSpace = parentId === null;
  const fieldLabel = t(isSpace ? "newSpaceName" : "newChildName");

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (isPending) return;
    const typed = name.trim();
    if (typed === "") {
      onCancel();
      return;
    }
    const parsed = createChildPageNameSchema(t).safeParse(typed);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? t("newChildNameMax"));
      return;
    }
    const title = parsed.data;

    const request: PageCreateRequest = {
      parentId,
      slug: uniqueChildSlug(
        title,
        isSpace ? [...siblingSlugs, ...RESERVED_ROOT_SLUGS] : siblingSlugs
      ),
      position: null,
      compliance: false,
      translations: [{ locale: contentLocaleOf(locale), title, body: "" }],
    };
    createPage.mutate(request, {
      onSuccess: (response) => {
        onCreated(parentId);
        if (response.data) {
          router.push(pageEditHref(response.data.id));
        }
      },
    });
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === "Escape") {
      event.preventDefault();
      event.stopPropagation();
      onCancel();
    }
  };

  return (
    <form onSubmit={handleSubmit} className="px-1 py-1 group-data-[collapsible=icon]:hidden">
      <Input
        // The field opens on a click of "+", so it takes the focus at once.
        autoFocus
        value={name}
        onChange={(event) => {
          setName(event.target.value);
          setError(null);
        }}
        onKeyDown={handleKeyDown}
        disabled={isPending}
        placeholder={fieldLabel}
        aria-label={fieldLabel}
        aria-invalid={error !== null}
        className={cn(OPS_GRID_SURFACE, OPS_GRID_HIGHLIGHT, "h-7 text-[13px]")}
      />
      {error !== null && (
        <p role="alert" className="text-destructive mt-1 px-1 text-xs">
          {error}
        </p>
      )}
    </form>
  );
}
