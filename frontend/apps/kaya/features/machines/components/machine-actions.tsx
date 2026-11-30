"use client";

import { useRef, useState } from "react";
import { Ban, KeyRound, MoreVertical, RotateCw, type LucideIcon } from "lucide-react";

import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { useIdentity } from "@/lib/identity/identity-context";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";

import {
  useRetireMachine,
  useRevokeMachineToken,
  useRotateMachineToken,
} from "../hooks/use-machines";
import type { MachineResponse } from "../schemas";
import { machinePermissions, type CloudKeyAgent } from "./machine-text";
import { TokenReveal } from "./token-reveal";

type MachineActionKind = "rotate" | "revoke" | "retire";

/** One action on a machine: how it is offered and the confirmation it asks for. */
type MachineAction = {
  kind: MachineActionKind;
  label: string;
  icon: LucideIcon;
  /** Revoking and retiring stop the recorder; rotating hands it a new token. */
  destructive: boolean;
  title: string;
  description: string;
  confirmLabel: string;
  onConfirm: () => Promise<unknown>;
};

export type MachineActionsProps = {
  machine: MachineResponse;
  /** The agent whose cloud key the machine is; null or left out for a person's machine. */
  agent?: CloudKeyAgent | null;
  /**
   * "buttons" shows one button per action, as on the machine's page; "menu"
   * puts them behind one icon button, so a table row stays compact.
   */
  layout?: "buttons" | "menu";
};

/**
 * The words of the actions. A person's machine holds a token its recorder
 * sends with; an agent's cloud key is that token, kept by an admin for the
 * agent's runs.
 */
function actionTexts(machine: MachineResponse, agent: CloudKeyAgent | null) {
  const name = machine.machineName;
  const prefix = machine.token?.tokenPrefix ?? "";
  if (agent !== null) {
    return {
      rotateLabel: machine.token ? "Rotate key" : "New key",
      rotateTitle: `New cloud key for ${agent.name}`,
      rotateDescription: machine.token
        ? `The current key (${prefix}…) stops working at once. The runs of ${agent.name} record nothing until you store the new key where they read it.`
        : `The cloud key of ${agent.name} has no live key. A new one lets its runs record again.`,
      rotateConfirm: machine.token ? "Rotate" : "Create key",
      revokeLabel: "Revoke key",
      revokeTitle: `Revoke the cloud key of ${agent.name}`,
      revokeDescription: `The key ${prefix}… stops working at once and the runs of ${agent.name} record nothing until an admin rotates it. The cloud key stays active.`,
      retireTitle: `Retire the cloud key of ${agent.name}`,
      retireDescription: `The cloud key ${name} is retired and its key revoked. Its sessions stay. Registering a cloud key named ${name} for ${agent.name} again brings it back with a new key.`,
    };
  }
  return {
    rotateLabel: machine.token ? "Rotate token" : "New token",
    rotateTitle: `New token for ${name}`,
    rotateDescription: machine.token
      ? `The current token (${prefix}…) stops working at once. The recorder on ${name} sends nothing until you store the new token there.`
      : `${name} has no live token. A new one lets its recorder send again.`,
    rotateConfirm: machine.token ? "Rotate" : "Create token",
    revokeLabel: "Revoke token",
    revokeTitle: `Revoke the token of ${name}`,
    revokeDescription: `The token ${prefix}… stops working at once and ${name} records nothing more until its user creates a new one. The machine stays active.`,
    retireTitle: `Retire ${name}`,
    retireDescription: `${name} is retired and its token revoked. Its sessions stay. Registering the same machine name again brings it back with a new token.`,
  };
}

/** The machine's token and retirement actions, each offered only to who may use it. */
export function MachineActions({ machine, agent = null, layout = "buttons" }: MachineActionsProps) {
  const { me, can } = useIdentity();
  const rotate = useRotateMachineToken();
  const revoke = useRevokeMachineToken();
  const retire = useRetireMachine();
  const [token, setToken] = useState<string | null>(null);
  const [confirming, setConfirming] = useState<MachineActionKind | null>(null);
  const menuTrigger = useRef<HTMLButtonElement>(null);
  const allowed = machinePermissions(machine, me.id, can("ADMIN"), agent !== null);
  const texts = actionTexts(machine, agent);

  const actions: MachineAction[] = [];
  if (allowed.rotate) {
    actions.push({
      kind: "rotate",
      label: texts.rotateLabel,
      icon: RotateCw,
      destructive: false,
      title: texts.rotateTitle,
      description: texts.rotateDescription,
      confirmLabel: texts.rotateConfirm,
      onConfirm: async () => {
        const response = await rotate.mutateAsync(machine.id);
        const plaintext = response.data?.token;
        if (plaintext === undefined) {
          throw new Error("Kaya issued the token but sent no value. Rotate again.");
        }
        setToken(plaintext);
        // The reveal holds the only copy of the token from here on.
        rotate.reset();
      },
    });
  }
  if (allowed.revoke) {
    actions.push({
      kind: "revoke",
      label: texts.revokeLabel,
      icon: KeyRound,
      destructive: true,
      title: texts.revokeTitle,
      description: texts.revokeDescription,
      confirmLabel: "Revoke",
      onConfirm: () => revoke.mutateAsync(machine.id),
    });
  }
  if (allowed.retire) {
    actions.push({
      kind: "retire",
      label: "Retire",
      icon: Ban,
      destructive: true,
      title: texts.retireTitle,
      description: texts.retireDescription,
      confirmLabel: "Retire",
      onConfirm: () => retire.mutateAsync(machine.id),
    });
  }

  // A refresh can take away the action being confirmed, for example once the
  // token was revoked elsewhere. Its dialog then unmounts without closing, and
  // the kept choice would reopen it unasked once the action is offered again.
  if (confirming !== null && !actions.some((action: MachineAction) => action.kind === confirming)) {
    setConfirming(null);
  }

  if (actions.length === 0) return null;

  const reveal = (
    <TokenReveal
      token={token}
      machineName={machine.machineName}
      agentName={agent?.name ?? null}
      onClose={() => setToken(null)}
    />
  );

  if (layout === "buttons") {
    return (
      <div className="flex flex-wrap gap-2">
        {actions.map((action: MachineAction) => (
          <ConfirmDialog
            key={action.kind}
            trigger={
              <Button variant="outline" size="sm">
                <action.icon aria-hidden />
                {action.label}
              </Button>
            }
            title={action.title}
            description={action.description}
            confirmLabel={action.confirmLabel}
            destructive={action.destructive}
            onConfirm={action.onConfirm}
          />
        ))}
        {reveal}
      </div>
    );
  }

  const safe = actions.filter((action: MachineAction) => !action.destructive);
  const destructive = actions.filter((action: MachineAction) => action.destructive);
  const item = (action: MachineAction) => (
    <DropdownMenuItem
      key={action.kind}
      variant={action.destructive ? "destructive" : "default"}
      onSelect={() => setConfirming(action.kind)}
    >
      <action.icon aria-hidden />
      {action.label}
    </DropdownMenuItem>
  );

  // The confirmations sit beside the menu, not inside it: the menu unmounts
  // its items when it closes, which would take an open dialog with it.
  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button ref={menuTrigger} variant="ghost" size="icon-sm">
            <MoreVertical aria-hidden />
            <span className="sr-only">Actions for {machine.machineName}</span>
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          {safe.map(item)}
          {safe.length > 0 && destructive.length > 0 && <DropdownMenuSeparator />}
          {destructive.map(item)}
        </DropdownMenuContent>
      </DropdownMenu>
      {actions.map((action: MachineAction) => (
        <ConfirmDialog
          key={action.kind}
          open={confirming === action.kind}
          onOpenChange={(open: boolean) => {
            // An action that finishes after its dialog was dismissed closes only
            // its own confirmation, not one the user opened since.
            if (!open) {
              setConfirming((current: MachineActionKind | null) =>
                current === action.kind ? null : current
              );
            }
          }}
          onCloseAutoFocus={(event: Event) => {
            event.preventDefault();
            menuTrigger.current?.focus();
          }}
          title={action.title}
          description={action.description}
          confirmLabel={action.confirmLabel}
          destructive={action.destructive}
          onConfirm={action.onConfirm}
        />
      ))}
      {reveal}
    </>
  );
}
