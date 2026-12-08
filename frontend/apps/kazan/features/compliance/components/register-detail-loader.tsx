"use client";

import type { ReactNode } from "react";
import type { UseQueryResult } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import type { ApiResponse } from "@oba/shared/schema";
import { DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { ComplianceLoadError } from "./compliance-load-error";

interface RegisterDetailLoaderProps<T> {
  /** The dialog's title while the item is read or could not be read. */
  title: string;
  query: UseQueryResult<ApiResponse<T>>;
  children: (detail: T) => ReactNode;
}

/**
 * The edit dialog of a register item reads the item by id first, because
 * only the detail carries the version and the link ids the save is based on.
 * Until it arrives the dialog says so; a failed read shows the error with a
 * retry instead of a form that could not be saved.
 */
export function RegisterDetailLoader<T>({ title, query, children }: RegisterDetailLoaderProps<T>) {
  const t = useTranslations("compliance.register");
  const tCommon = useTranslations("common");
  const detail = query.data?.data;

  if (detail && !query.isError) return <>{children(detail)}</>;
  return (
    <>
      <DialogHeader>
        <DialogTitle>{title}</DialogTitle>
        <DialogDescription className="sr-only">{title}</DialogDescription>
      </DialogHeader>
      {query.isError || (!query.isPending && !detail) ? (
        <ComplianceLoadError
          message={t("detailLoadError")}
          isRetrying={query.isFetching}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <p className="text-muted-foreground py-8 text-center text-sm" aria-busy="true">
          {tCommon("loading")}
        </p>
      )}
    </>
  );
}
