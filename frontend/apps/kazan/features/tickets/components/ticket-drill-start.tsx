"use client";

import { useMemo, useState, type ReactNode } from "react";
import {
  FormProvider,
  useForm,
  useFormContext,
  useWatch,
  type UseFormReturn,
} from "react-hook-form";
import { useTranslations } from "next-intl";
import { AlertCircle, Loader2, Play } from "lucide-react";
import { SelectField, type SelectOption } from "@oba/shared/features/form/components";
import { AgentFlow } from "@oba/shared/features/users/schema";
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
import type { BoardMembersState, TicketPickerUser } from "../hooks/use-ticket-form";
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
 * The agents of the board a drill can be given to, by name. Only an agent with
 * a routine is started on a ticket: one that the server runs itself, by calling
 * a model, would be assigned and then never write a plan, without a word. One
 * without Kazan access is left out unless it is on the ticket, since the server
 * refuses to assign it.
 */
export function drillAgentOptions(
  users: readonly TicketPickerUser[],
  assigneeIds: readonly string[]
): SelectOption[] {
  return users
    .filter(
      (user) =>
        isAgent(user) &&
        user.agentFlow === AgentFlow.ROUTINE &&
        (user.kazanAccess || assigneeIds.includes(user.id))
    )
    .map((user) => ({
      value: user.id,
      label: [user.firstName, user.lastName].filter(Boolean).join(" ") || user.email || user.id,
    }));
}

/**
 * Adds a started agent to the assignees of the open ticket form. The form does
 * not follow the saved ticket, and it sends every assignee it holds, so without
 * this the next save would take the agent off the ticket and cancel its run.
 * Every other field keeps what the user typed.
 */
export function addAgentToTicketForm(
  form: Pick<UseFormReturn<TicketFormValues>, "getValues" | "setValue">,
  agentUserId: string
): void {
  const assigneeIds = form.getValues("assigneeIds") ?? [];
  if (assigneeIds.includes(agentUserId)) return;
  form.setValue("assigneeIds", [...assigneeIds, agentUserId]);
}

interface TicketDrillStartProps {
  ticket: TicketDetailResponse;
  boardId: string;
  users: readonly TicketPickerUser[];
  members: BoardMembersState;
  onVersionConflict: (boardId: string, ticketId: string) => Promise<void>;
}

/** The Start drill button of a saved drill, which asks for the agent before it starts anything. */
export function TicketDrillStart({
  ticket,
  boardId,
  users,
  members,
  onVersionConflict,
}: TicketDrillStartProps) {
  const t = useTranslations("ticket.drill.start");
  const [open, setOpen] = useState(false);
  const ticketForm = useFormContext<TicketFormValues>();
  const { isDirty } = ticketForm.formState;
  const startDrill = useStartDrill(boardId, ticket, {
    onStarted: (agentUserId) => {
      addAgentToTicketForm(ticketForm, agentUserId);
      setOpen(false);
    },
    onVersionConflict,
  });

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
      <Dialog open={open} onOpenChange={(next) => !startDrill.isPending && setOpen(next)}>
        <DialogContent className="sm:max-w-[440px]">
          <DialogHeader>
            <DialogTitle>{t("title")}</DialogTitle>
            <DialogDescription>{t("description")}</DialogDescription>
          </DialogHeader>
          <DrillAgentChoice members={members}>
            <DrillAgentForm
              ticket={ticket}
              users={users}
              hasUnsavedChanges={isDirty}
              isStarting={startDrill.isPending}
              onStart={(agentUserId) => startDrill.mutate(agentUserId)}
              onClose={() => setOpen(false)}
            />
          </DrillAgentChoice>
        </DialogContent>
      </Dialog>
    </>
  );
}

/**
 * Shows the agent choice once the board's members are read. Before that an
 * empty list does not mean that the board has no agent, and the form sets its
 * up-front choice only when it mounts.
 */
export function DrillAgentChoice({
  members,
  children,
}: {
  members: BoardMembersState;
  children: ReactNode;
}) {
  const t = useTranslations("ticket.drill.start");

  if (members.isLoading) {
    return (
      <div role="status" aria-label={t("loading")} className="flex justify-center py-8">
        <Loader2 className="text-muted-foreground h-5 w-5 animate-spin" aria-hidden />
      </div>
    );
  }
  if (members.isError) {
    return (
      <div className="flex flex-col gap-4">
        <InlineAlert variant="danger" icon={<AlertCircle />} description={t("loadFailed")} />
        <DialogFooter>
          <Button type="button" onClick={members.retry}>
            {t("retry")}
          </Button>
        </DialogFooter>
      </div>
    );
  }
  return children;
}

interface DrillAgentFormProps extends Pick<TicketDrillStartProps, "ticket" | "users"> {
  hasUnsavedChanges: boolean;
  isStarting: boolean;
  onStart: (agentUserId: string) => void;
  onClose: () => void;
}

/**
 * The agent choice. An agent already on the ticket is chosen up front, and so
 * is the only one there is. It is a form of its own, apart from the ticket's:
 * the agent works from the saved ticket, so unsaved changes are pointed out.
 */
export function DrillAgentForm({
  ticket,
  users,
  hasUnsavedChanges,
  isStarting,
  onStart,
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
          disabled={isStarting}
        />
        <DialogFooter>
          <Button type="button" variant="ghost" onClick={onClose} disabled={isStarting}>
            {tCommon("cancel")}
          </Button>
          <Button
            type="button"
            disabled={!agentUserId || isStarting}
            onClick={() => onStart(agentUserId)}
          >
            {isStarting && <Loader2 className="mr-2 h-4 w-4 animate-spin" />}
            {t("confirm")}
          </Button>
        </DialogFooter>
      </div>
    </FormProvider>
  );
}
