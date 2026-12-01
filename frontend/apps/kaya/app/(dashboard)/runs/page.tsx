import type { Metadata } from "next";

import { RunsPage } from "@/features/agent-runs/components";

export const metadata: Metadata = {
  title: "Runs",
};

export default function RunsRoute() {
  return <RunsPage />;
}
