"use client";

import { useMemo, useState } from "react";
import { FormProvider, useForm, useFormContext, useWatch } from "react-hook-form";
import { useTranslations } from "next-intl";
import { AlertCircle, Loader2, Play } from "lucide-react";
import { SelectField, type SelectOption } from "@oba/shared/features/form/components";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { InlineAlert } from "@/components/ui/inline-alert";
import { isAgent } from "@/lib/agent-member";
import { useStartDrill } from "../hooks/use-start-drill";
import type { TicketPickerUser } from "../hooks/use-ticket-form";
import {
  TicketStatus,
  TicketType,
  type TicketDetailResponse,
  type TicketFormValues,
} from "../schemas";

/** Whether a saved ticket is a drill an agent can start on: the server starts one only from To Do. */
export function isDrillStartable(ticket: TicketDetailResponse): boolean {
  return ticket.type === TicketType.DRILL && ticket.status === TicketStatus.TODO && !!ticket.board;
}

/**
 * The agents of the board a drill can be given to, by name. One without Kazan
 * access is left out unless it is on the ticket, since the server refuses to
 * assign it.
 */
export function drillAgentOptions(
  users: readonly TicketPickerUser[],
  assigneeIds: readonly string[]
): SelectOption[] {
  return users
    .filter((user) => isAgent(user) && (user.kazanAccess || assigneeIds.includes(user.id)))
    .map((user) => ({
      value: user.id,
      label: [user.firstName, user.lastName].filter(Boolean).join(" ") || user.email || user.id,
    }));
}

interface TicketDrillStartProps {
  ticket: TicketDetailResponse;
  boardId: string;
  users: readonly TicketPickerUser[];
}

/** The Start drill button of a saved drill, which asks for the agent before it starts anything. */
export function TicketDrillStart({ ticket, boardId, users }: TicketDrillStartProps) {
  const t = useTranslations("ticket.drill.start");
  const [open, setOpen] = useState(false);
  const { isDirty } = useFormContext<TicketFormValues>().formState;

  return (
    <>
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="self-start"
        onClick={() => setOpen(true)}
      >
        <Play className="mr-2 h-3.5 w-3.5" aria-hidden />
        {t("button")}
      </Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="sm:max-w-[440px]">
          <DialogHeader>
            <DialogTitle>{t("title")}</DialogTitle>
            <DialogDescription>{t("description")}</DialogDescription>
          </DialogHeader>
          <DrillAgentForm
            ticket={ticket}
            boardId={boardId}
            users={users}
            hasUnsavedChanges={isDirty}
            onClose={() => setOpen(false)}
          />
        </DialogContent>
      </Dialog>
    </>
  );
}

interface DrillAgentFormProps extends TicketDrillStartProps {
  hasUnsavedChanges: boolean;
  onClose: () => void;
}

/**
 * The agent choice. An agent already on the ticket is chosen up front, and so
 * is the only one there is. It is a form of its own, apart from the ticket's:
 * the start works on the saved ticket, and it reloads the ticket's form, so
 * unsaved changes are announced as lost.
 */
export function DrillAgentForm({
  ticket,
  boardId,
  users,
  hasUnsavedChanges,
  onClose,
}: DrillAgentFormProps) {
  const t = useTranslations("ticket.drill.start");
  const tCommon = useTranslations("common");
  const assigneeIds = useMemo(
    () => (ticket.assignees ?? []).map((assignee) => assignee.userId),
    [ticket.assignees]
  );
  const options = useMemo(() => drillAgentOptions(users, assigneeIds), [users, assigneeIds]);
  const assigned = options.find((option) => assigneeIds.includes(String(option.value)));
  const preselected = assigned ?? (options.length === 1 ? options[0] : undefined);
  const form = useForm<{ agentUserId: string }>({
    defaultValues: { agentUserId: preselected ? String(preselected.value) : "" },
  });
  const agentUserId = useWatch({ control: form.control, name: "agentUserId" });
  const startDrill = useStartDrill(boardId, ticket);

  if (options.length === 0) {
    return <InlineAlert variant="warning" icon={<AlertCircle />} description={t("noAgents")} />;
  }

  return (
    <FormProvider {...form}>
      <div className="flex flex-col gap-4">
        {hasUnsavedChanges && (
          <InlineAlert variant="warning" icon={<AlertCircle />} description={t("unsaved")} />
        )}
        <SelectField
          name="agentUserId"
          label={t("agent")}
          control={form.control}
          options={options}
          placeholder={t("agentPlaceholder")}
          searchPlaceholder={tCommon("search")}
          disabled={startDrill.isPending}
        />
        <DialogFooter>
          <Button type="button" variant="ghost" onClick={onClose} disabled={startDrill.isPending}>
            {tCommon("cancel")}
          </Button>
          <Button
            type="button"
            disabled={!agentUserId || startDrill.isPending}
            onClick={() => startDrill.mutate(agentUserId, { onSuccess: onClose })}
          >
            {startDrill.isPending && <Loader2 className="mr-2 h-4 w-4 animate-spin" />}
            {t("confirm")}
          </Button>
        </DialogFooter>
      </div>
    </FormProvider>
  );
}
