"use client";

import { FormProvider, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useCallback, useEffect, useMemo } from "react";
import { useTranslations } from "next-intl";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import {
  SelectField,
  TextField,
  type SelectOption,
} from "@oba/shared/features/form";
import { UserPlus, type LucideIcon } from "lucide-react";
import {
  createInvitationFormSchema,
  type CreateInvitationForm,
} from "@oba/shared/features/organizations/schemas";
import { useCreateInvitation } from "../hooks/use-invitations";
import { INVITABLE_ROLE_OPTIONS } from "../lib/member-roles";
import { useEmailPolicy } from "../hooks/use-email-policy";
import { emailPolicyRefusalOf, emailPolicyRefusalOfError } from "../lib/email-policy";
import { GuestEmailPolicy } from "../schemas";

interface CreateInvitationDialogProps {
  organizationId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export function CreateInvitationDialog({
  organizationId,
  open,
  onOpenChange,
}: CreateInvitationDialogProps) {
  const t = useTranslations("organization");
  // The dialog opens for an OWNER or ADMIN only, who may read the policy.
  // Until it loads, or when its read fails, the dialog checks nothing more
  // and the API's refusal is shown on the field instead.
  const policy = useEmailPolicy(organizationId).data?.data;
  const allowedDomains = policy?.allowedDomains ?? [];
  const guestsRefused =
    allowedDomains.length > 0 && policy?.guestPolicy === GuestEmailPolicy.NO_GUESTS;
  const schema = useMemo(
    () =>
      createInvitationFormSchema(t).superRefine(({ email, role }, ctx) => {
        const refusal = policy ? emailPolicyRefusalOf(email, role, policy) : null;
        if (refusal) {
          ctx.addIssue({
            code: "custom",
            path: ["email"],
            message: t(`emailPolicy.refusals.${refusal}`),
          });
        }
      }),
    [t, policy]
  );
  const createInvitation = useCreateInvitation(organizationId);

  const form = useForm<CreateInvitationForm>({
    resolver: zodResolver(schema),
    defaultValues: { email: "", role: "MEMBER" },
    mode: "onChange",
  });

  // The address is judged for the chosen role under the loaded policy, so a
  // change of either re-checks an address already typed.
  const role = useWatch({ control: form.control, name: "role" });
  useEffect(() => {
    if (form.getValues("email")) void form.trigger("email");
  }, [form, role, policy]);

  // GUEST leaves the options under NO_GUESTS, so a chosen GUEST falls back to MEMBER.
  useEffect(() => {
    if (guestsRefused && form.getValues("role") === "GUEST") {
      form.setValue("role", "MEMBER", { shouldValidate: true });
    }
  }, [form, guestsRefused]);

  // An address the API refuses under the e-mail policy is shown on the
  // field; any other failure by the toast in useCreateInvitation's onError.
  // The dialog then stays open with the entered values.
  const onSubmit = (data: CreateInvitationForm) => {
    createInvitation.mutate(data, {
      onSuccess: () => {
        form.reset();
        onOpenChange(false);
      },
      onError: (error) => {
        const refusal = emailPolicyRefusalOfError(error);
        if (refusal) {
          form.setError("email", { type: "server", message: t(`emailPolicy.refusals.${refusal}`) });
        }
      },
    });
  };

  // OWNER is never offered: an owner is made by promotion only. GUEST is not
  // offered when the organization accepts no guests. The role icon travels in
  // `meta` and is drawn by `renderRoleOption`.
  const roleOptions = useMemo<SelectOption[]>(
    () =>
      INVITABLE_ROLE_OPTIONS.filter(({ value }) => !guestsRefused || value !== "GUEST").map(
        ({ value, icon }) => ({
          value,
          label: t(`members.roles.${value}`),
          meta: { icon },
        })
      ),
    [t, guestsRefused],
  );

  const renderRoleOption = useCallback((option: SelectOption) => {
    const Icon = option.meta?.icon as LucideIcon | undefined;
    return (
      <div className="flex items-center gap-2">
        {Icon && <Icon className="h-4 w-4" />}
        <span>{option.label}</span>
      </div>
    );
  }, []);

  const handleOpenChange = (isOpen: boolean) => {
    // Closing resets the form, which must not happen under a running request.
    if (createInvitation.isPending) return;
    if (!isOpen) form.reset();
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-[440px]">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <UserPlus className="h-5 w-5 text-primary" />
            {t("invitations.createTitle")}
          </DialogTitle>
          <DialogDescription>
            {t("invitations.createDescription")}
          </DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form
            onSubmit={form.handleSubmit(onSubmit)}
            className="space-y-4 py-2"
          >
            <TextField
              name="email"
              label={t("invitations.email")}
              placeholder={t("invitations.emailPlaceholder")}
              description={
                allowedDomains.length > 0
                  ? t("emailPolicy.inviteHint", { domains: allowedDomains.join(", ") })
                  : undefined
              }
              control={form.control}
              required
              disabled={createInvitation.isPending}
            />

            <SelectField
              name="role"
              label={t("invitations.role")}
              control={form.control}
              options={roleOptions}
              renderOption={renderRoleOption}
              disabled={createInvitation.isPending}
            />

            <DialogFooter>
              <Button
                type="button"
                variant="ghost"
                onClick={() => handleOpenChange(false)}
                disabled={createInvitation.isPending}
              >
                {t("invitations.cancel")}
              </Button>
              <Button
                type="submit"
                disabled={createInvitation.isPending || !form.formState.isValid}
              >
                {createInvitation.isPending
                  ? t("invitations.sending")
                  : t("invitations.send")}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}
