"use client";

import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo } from "react";
import { useTranslations } from "next-intl";
import { GitBranch } from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import { TextField } from "@oba/shared/features/form";
import {
  memberGithubLoginFormSchema,
  type MemberGithubLoginFormValues,
  type OrganizationMemberRow,
} from "../schemas";
import { toMemberGithubLoginRequest } from "../lib/member-request";
import {
  GITHUB_LOGIN_FORM_ERROR_CODES,
  githubLoginRefusalOf,
} from "../lib/member-github-login-error";
import { useUpdateMemberGithubLogin } from "../hooks/use-organization-members";

interface MemberGithubLoginDialogProps {
  organizationId: string;
  /** The person whose login is set; null while the dialog is closed. */
  member: OrganizationMemberRow | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/**
 * Sets or removes a person's GitHub login. The login belongs to their
 * membership of this organization only, so another organization's
 * administrators cannot set it for them.
 */
export function MemberGithubLoginDialog({
  organizationId,
  member,
  open,
  onOpenChange,
}: MemberGithubLoginDialogProps) {
  const t = useTranslations("organization");
  const schema = useMemo(() => memberGithubLoginFormSchema(t), [t]);
  const updateLogin = useUpdateMemberGithubLogin(organizationId, {
    formErrorCodes: GITHUB_LOGIN_FORM_ERROR_CODES,
  });
  const isPending = updateLogin.isPending;
  // A refusal that no field can show, read from the last save: the caller may
  // not set logins, or the API could not read the request.
  const refusal = githubLoginRefusalOf(updateLogin.error);
  const dialogError = refusal?.target === "dialog" ? t(refusal.messageKey) : null;

  const form = useForm<MemberGithubLoginFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { githubLogin: member?.githubLogin ?? "" },
    mode: "onChange",
  });

  // The dialog stays mounted between openings; each opening starts from the
  // member's current login and without the refusal of an earlier save.
  const { reset: resetUpdate } = updateLogin;
  useEffect(() => {
    if (open) {
      form.reset({ githubLogin: member?.githubLogin ?? "" });
      resetUpdate();
    }
  }, [open, member, form, resetUpdate]);

  const close = () => {
    form.reset({ githubLogin: "" });
    updateLogin.reset();
    onOpenChange(false);
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing resets the form, which must not happen under a running request.
    if (isPending) return;
    if (!isOpen) {
      close();
      return;
    }
    onOpenChange(isOpen);
  };

  // A taken or malformed login is shown on the field, a 400 or 403 as the
  // dialog's error below it: the hook skips its toast for those codes. Every
  // other failure is shown by the hook's toast, and the dialog stays open
  // with the entered login.
  const showFieldError = (error: Error) => {
    const fieldRefusal = githubLoginRefusalOf(error);
    if (fieldRefusal?.target === "field") {
      form.setError("githubLogin", { type: "server", message: t(fieldRefusal.messageKey) });
    }
  };

  const onSubmit = (values: MemberGithubLoginFormValues) => {
    if (!member) return;
    updateLogin.mutate(
      { userId: member.userId, data: toMemberGithubLoginRequest(values) },
      { onSuccess: close, onError: showFieldError }
    );
  };

  const name = member ? `${member.firstName} ${member.lastName}` : "";

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-[440px]">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <GitBranch className="text-primary h-5 w-5" />
            {t("members.githubLoginTitle", { name })}
          </DialogTitle>
          <DialogDescription>{t("members.githubLoginDescription")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="githubLogin"
              label={t("members.githubLogin")}
              placeholder={t("members.githubLoginPlaceholder")}
              description={t("members.githubLoginHint")}
              control={form.control}
              autoComplete="off"
              disabled={isPending}
            />

            {dialogError && (
              <p className="text-error text-sm" role="alert">
                {dialogError}
              </p>
            )}

            <DialogFooter>
              <Button
                type="button"
                variant="ghost"
                onClick={() => handleOpenChange(false)}
                disabled={isPending}
              >
                {t("members.cancel")}
              </Button>
              <Button type="submit" disabled={isPending || !form.formState.isValid || !member}>
                {isPending ? t("members.githubLoginSaving") : t("members.githubLoginSave")}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
