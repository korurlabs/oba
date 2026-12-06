import type { Metadata } from "next";
import { Suspense } from "react";

import { PathMappingPage } from "@/features/path-mappings/components";

export const metadata: Metadata = {
  title: "Path mapping",
};

/** How every source in .agents/ reaches each AI tool; the scope and the filters live in the URL. */
export default function PathMappingRoute() {
  return (
    <Suspense>
      <PathMappingPage />
    </Suspense>
  );
}
