import type { useTranslations } from "next-intl";

import type { MachineAgent, MachineResponse } from "../schemas";

/** The translator of the `machines` messages, for the machine texts built outside a component. */
export type MachinesTranslator = ReturnType<typeof useTranslations<"machines">>;

/**
 * The command a developer runs, in any directory, to store a new recorder
 * token. kagi reads the token from the terminal, because a token in the
 * command line stays in the shell history and shows in the process list.
 */
export const TOKEN_COMMAND =
  "kagi secrets set --personal --path /skills/recorder --from-file /dev/stdin";

/** What the developer types into TOKEN_COMMAND before pasting the token. */
export const TOKEN_LINE_START = "SKILLS_RECORDER_TOKEN=";

/** The agents by their user id, which is the `userId` of their machines. */
export function agentsByUserId(agents: readonly MachineAgent[]): ReadonlyMap<string, MachineAgent> {
  return new Map(agents.map((agent: MachineAgent) => [agent.id, agent]));
}

/** The agent a cloud key belongs to: its user id and its name. */
export type CloudKeyAgent = Pick<MachineAgent, "id" | "name">;

/**
 * The agent whose cloud key the machine is, or null for a person's machine.
 * The machine names its user's kind and, for an agent, the agent's name, so
 * every member sees which machines are cloud keys. An older API leaves the
 * kind out; then only the organization's agent list tells, which an OWNER or
 * ADMIN may read, and for anyone else the machine stays a person's machine.
 */
export function cloudKeyAgent(
  machine: Pick<MachineResponse, "userId" | "userDisplayName" | "userKind">,
  agents: ReadonlyMap<string, MachineAgent>
): CloudKeyAgent | null {
  if (machine.userKind === undefined) return agents.get(machine.userId) ?? null;
  return machine.userKind === "AGENT"
    ? { id: machine.userId, name: machine.userDisplayName ?? machine.userId }
    : null;
}

/** Whether a machine leaves out its user's kind, so that only the agent list tells its cloud keys. */
export function needsAgentList(machines: readonly Pick<MachineResponse, "userKind">[]): boolean {
  return machines.some(
    (machine: Pick<MachineResponse, "userKind">) => machine.userKind === undefined
  );
}

/** How the owner's membership of the organization stands, when it is not an active one. */
export type OwnerMembership = "disabled" | "formerMember";

/**
 * What a machine's owner is beside their name: nothing while they are an
 * active member, disabled once an admin disabled them, and no longer a member
 * once the answer sends null because they left the organization. The web app
 * deploys apart from the API, so an answer without the field says nothing
 * about the owner and gets no marker.
 */
export function ownerMembership(
  machine: Pick<MachineResponse, "memberStatus">
): OwnerMembership | null {
  if (machine.memberStatus === "DISABLED") return "disabled";
  if (machine.memberStatus === null) return "formerMember";
  return null;
}

/** The agents a cloud key may be registered for: the active ones. */
export function cloudKeyAgentOptions(agents: readonly MachineAgent[]): MachineAgent[] {
  return agents.filter((agent: MachineAgent) => agent.status === "ACTIVE");
}

/**
 * What a user may do to a machine. "Self" is the machine's user being the
 * signed-in user. Rotation hands out a plaintext token, so only the machine's
 * own user rotates a person's machine. An agent never mints a credential, so
 * an admin rotates the agent's cloud key. The machine's user or an admin
 * revokes and retires.
 */
export function machinePermissions(
  machine: Pick<MachineResponse, "userId" | "status" | "token">,
  myUserId: string | null | undefined,
  isAdmin: boolean,
  isCloudKey = false
) {
  const self = myUserId !== null && myUserId !== undefined && machine.userId === myUserId;
  const active = machine.status === "ACTIVE";
  return {
    rotate: (self || (isAdmin && isCloudKey)) && active,
    revoke: (self || isAdmin) && active && machine.token !== null && machine.token !== undefined,
    retire: (self || isAdmin) && active,
  };
}
