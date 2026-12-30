"use client";

import { useTranslations } from "next-intl";
import { useState, type FormEvent } from "react";
import { Plus } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import { useMembers } from "@/features/members/hooks/use-members";
import type { MemberResponse } from "@/features/members/schemas";
import { firstIssue } from "@/lib/forms";
import { describeError } from "@/lib/api/error-text";
import { useIdentity } from "@/lib/identity/identity-context";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@oba/ui/sky/dialog";
import { Field, Input, NativeSelect } from "@oba/ui/sky/field";

import { useCreateMachine } from "../hooks/use-machines";
import { createMachineCreateRequestSchema } from "../schemas";
import type { IssuedToken } from "./token-reveal";

/** The select value for "the signed-in user". */
const SELF = "";

/** The members a machine may be registered for: active ones with Skills access, other than me. */
export function machineOwnerOptions(
  members: readonly MemberResponse[],
  myUserId: string
): MemberResponse[] {
  return members.filter(
    (member: MemberResponse) =>
      member.status === "ACTIVE" && member.role !== "GUEST" && member.userId !== myUserId
  );
}

/** The user select an admin gets; "Me" is the signed-in user. */
function UserSelect({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const t = useTranslations("machines");
  const tApi = useTranslations("apiErrors");
  const { me } = useIdentity();
  const members = useMembers();
  const options = machineOwnerOptions(members.data?.data ?? [], me.id);
  return (
    <Field
      label={t("table.user")}
      error={
        members.error === null
          ? null
          : t("newMachine.membersFailed", { reason: describeError(tApi, members.error) })
      }
      hint={t("newMachine.userHint")}
    >
      <NativeSelect value={value} onChange={(event) => onChange(event.target.value)}>
        <option value={SELF}>{t("newMachine.me")}</option>
        {options.map((member: MemberResponse) => (
          <option key={member.userId} value={member.userId}>
            {`${member.displayName} (${member.email})`}
          </option>
        ))}
      </NativeSelect>
    </Field>
  );
}

export type NewMachineDialogProps = {
  /** Receives the new machine's token, which the caller shows once. */
  onCreated: (issued: IssuedToken) => void;
};

/**
 * Registers a machine and hands its recorder token to `onCreated`. A
 * member registers their own machines; an admin may pick another user.
 */
export function NewMachineDialog({ onCreated }: NewMachineDialogProps) {
  const t = useTranslations("machines");
  const tForms = useTranslations("forms");
  const tApi = useTranslations("apiErrors");
  const { can, me } = useIdentity();
  const create = useCreateMachine();
  const [open, setOpen] = useState(false);
  const [machineName, setMachineName] = useState("");
  const [user, setUser] = useState(SELF);
  const [error, setError] = useState<string | null>(null);
  const isAdmin = can("ADMIN");
  const forOther = user !== SELF && user !== me.id;

  // mutateAsync, not mutate: the list reload after a registration can unmount
  // this dialog before the answer arrives, and TanStack Query drops the
  // per-call callbacks of an unmounted mutate, which would lose the token.
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const parsed = createMachineCreateRequestSchema(t).safeParse({
      machineName,
      userId: forOther ? user : undefined,
    });
    if (!parsed.success) {
      setError(firstIssue(tForms, parsed.error));
      return;
    }
    setError(null);
    try {
      const response = await create.mutateAsync(parsed.data);
      const data = response.data;
      if (data === null || data === undefined) {
        setError(t("newMachine.noToken"));
        return;
      }
      setOpen(false);
      setMachineName("");
      onCreated({ token: data.token, machineName: data.machine.machineName, agentName: null });
      // The page holds the only copy of the token from here on.
      create.reset();
    } catch (failure: unknown) {
      setError(describeError(tApi, failure));
    }
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next: boolean) => {
        setOpen(next);
        if (!next) setError(null);
      }}
    >
      <DialogTrigger asChild>
        <Button>
          <Plus className="size-4" aria-hidden />
          {t("newMachine.title")}
        </Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={(event) => void submit(event)} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{t("newMachine.title")}</DialogTitle>
            <DialogDescription>{t("newMachine.description")}</DialogDescription>
          </DialogHeader>
          <Field label={t("newMachine.name")}>
            <Input
              value={machineName}
              maxLength={255}
              autoFocus
              placeholder={t("newMachine.namePlaceholder")}
              onChange={(event) => setMachineName(event.target.value)}
            />
          </Field>
          {isAdmin && <UserSelect value={user} onChange={setUser} />}
          {error !== null && (
            <p className="text-error text-sm" role="alert">
              {error}
            </p>
          )}
          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              onClick={() => setOpen(false)}
              disabled={create.isPending}
            >
              {t("cancel")}
            </Button>
            <Button type="submit" disabled={create.isPending}>
              {t("register")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
