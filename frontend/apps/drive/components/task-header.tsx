import type { ReactNode } from "react";
import { ArrowLeft } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";

/**
 * The top of a page that does one thing with one document, such as making or
 * editing it: the way back, what the page does and the name it does it to.
 */
export function TaskHeader({
  backHref,
  backLabel,
  kicker,
  title,
  children,
}: {
  backHref: string;
  backLabel: string;
  kicker: string;
  title: ReactNode;
  /** Stands at the end of the header, below the title on a narrow page. */
  children?: ReactNode;
}) {
  return (
    <div className="bg-card flex min-h-[68px] shrink-0 flex-wrap items-center gap-x-3 gap-y-2 border-b py-2.5 pr-4 pl-3 sm:pr-6 sm:pl-4">
      <Button asChild variant="ghost" size="icon-sm" className="text-muted-foreground size-[34px]">
        <Link href={backHref} aria-label={backLabel} title={backLabel}>
          <ArrowLeft aria-hidden="true" />
        </Link>
      </Button>
      <div className="flex min-w-0 flex-1 flex-col gap-px">
        <span className="text-muted-foreground text-[12.5px]">{kicker}</span>
        <h1 className="text-[17px] leading-snug wrap-anywhere">{title}</h1>
      </div>
      {children}
    </div>
  );
}
