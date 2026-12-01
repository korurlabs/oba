import Link from "next/link";

import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState } from "@oba/ui/sky/page-states";

import { AGENT_PLANS_HREF } from "./agent-run-data";

/**
 * The entry of the agent runs. Runs belong to a Kazan ticket and Kaya lists
 * them per ticket only, so this page points to where a ticket's runs open:
 * its agent assignee in Kazan, and the agent plans in Plans.
 */
export function RunsPage() {
  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title="Runs"
        description="The plan, build and fix runs agents make for Kazan tickets."
      />
      <EmptyState
        title="Open a ticket's runs from Kazan"
        description="Each ticket has its own run page. Open it from the agent assigned to the ticket in Kazan. Agent plans wait for review in Plans."
        action={
          <Button asChild variant="outline" size="sm">
            <Link href={AGENT_PLANS_HREF}>Agent plans</Link>
          </Button>
        }
      />
    </div>
  );
}
