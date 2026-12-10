"use client";

import { useTranslations } from "next-intl";
import { useState, type FormEvent } from "react";
import { Cloud } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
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

import { useAgents, useCreateMachine } from "../hooks/use-machines";
import { createCloudKeyCreateRequestSchema, type MachineAgent } from "../schemas";
import { cloudKeyAgentOptions } from "./machine-text";
import type { IssuedToken } from "./token-reveal";

/** The select value while no agent is chosen. */
const NO_AGENT = "";

/** The agent select: the organization's active agents, or why there is none to choose. */
function AgentSelect({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const t = useTranslations("machines");
  const tApi = useTranslations("apiErrors");
  const agents = useAgents();
  const options = cloudKeyAgentOptions(agents.data?.data ?? []);
  const loaded = agents.data !== undefined;
  return (
    <Field
      label={t("table.agent")}
      error={
        agents.error === null
          ? null
          : t("newCloudKey.agentsFailed", { reason: describeError(tApi, agents.error) })
      }
      hint={t(loaded && options.length === 0 ? "newCloudKey.noAgent" : "newCloudKey.agentHint")}
    >
      <NativeSelect
        value={value}
        disabled={!loaded}
        onChange={(event) => onChange(event.target.value)}
      >
        <option value={NO_AGENT}>
          {t(loaded ? "newCloudKey.chooseAgent" : "newCloudKey.loadingAgents")}
        </option>
        {options.map((agent: MachineAgent) => (
          <option key={agent.id} value={agent.id}>
            {agent.name}
          </option>
        ))}
      </NativeSelect>
    </Field>
  );
}

export type NewCloudKeyDialogProps = {
  /** Receives the new key, which the caller shows once. */
  onCreated: (issued: IssuedToken) => void;
};

/**
 * Registers an agent's cloud key and hands the key to `onCreated`. An agent
 * never mints a credential, so an OWNER or ADMIN registers it for the agent;
 * anyone else gets no button. Registering a retired key's name again for the
 * same agent brings that key back with a new value.
 */
export function NewCloudKeyDialog({ onCreated }: NewCloudKeyDialogProps) {
  const t = useTranslations("machines");
  const tForms = useTranslations("forms");
  const tApi = useTranslations("apiErrors");
  const { can } = useIdentity();
  const create = useCreateMachine();
  const [open, setOpen] = useState(false);
  const [agentId, setAgentId] = useState(NO_AGENT);
  const [machineName, setMachineName] = useState("");
  const [error, setError] = useState<string | null>(null);

  if (!can("ADMIN")) return null;

  // mutateAsync, not mutate: the list reload after a registration can unmount
  // this dialog before the answer arrives, and TanStack Query drops the
  // per-call callbacks of an unmounted mutate, which would lose the key.
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const parsed = createCloudKeyCreateRequestSchema(t).safeParse({ machineName, userId: agentId });
    if (!parsed.success) {
      setError(firstIssue(tForms, parsed.error));
      return;
    }
    setError(null);
    try {
      const response = await create.mutateAsync(parsed.data);
      const data = response.data;
      if (data === null || data === undefined) {
        setError(t("newCloudKey.noKey"));
        return;
      }
      setOpen(false);
      setAgentId(NO_AGENT);
      setMachineName("");
      onCreated({
        token: data.token,
        machineName: data.machine.machineName,
        // The machine's user is the agent, so its display name is the agent's name.
        agentName: data.machine.userDisplayName ?? data.machine.userId,
      });
      // The page holds the only copy of the key from here on.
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
        <Button variant="outline">
          <Cloud className="size-4" aria-hidden />
          {t("newCloudKey.title")}
        </Button>
      </DialogTrigger>
      <DialogContent>
        <form onSubmit={(event) => void submit(event)} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{t("newCloudKey.title")}</DialogTitle>
            <DialogDescription>{t("newCloudKey.description")}</DialogDescription>
          </DialogHeader>
          <AgentSelect value={agentId} onChange={setAgentId} />
          <Field label={t("newCloudKey.name")} hint={t("newCloudKey.nameHint")}>
            <Input
              value={machineName}
              maxLength={255}
              placeholder={t("newCloudKey.namePlaceholder")}
              onChange={(event) => setMachineName(event.target.value)}
            />
          </Field>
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
