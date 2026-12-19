import { Button } from "@oba/ui/sky/button";
import { Plus } from "lucide-react";
import type * as React from "react";
import { useTranslations } from "next-intl";

interface AddTicketButtonProps extends React.ComponentProps<typeof Button> {
  /** The text of the button. A page that creates one kind of ticket names that kind. */
  label?: string;
}

export function AddTicketButton({ label, ...props }: AddTicketButtonProps) {
  const t = useTranslations();
  return (
    <Button type="button" size="sm" className="gap-1" {...props}>
      <Plus className="h-4 w-4" />
      <span className="hidden md:inline">{label ?? t("ticket.create")}</span>
      <kbd className="hidden border border-white/40 px-1 py-0.5 font-mono text-[10px] font-normal tracking-[0.08em] md:inline">
        ⌥N
      </kbd>
    </Button>
  );
}
