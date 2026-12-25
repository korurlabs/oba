import { cn } from "@oba/ui/lib/utils";

/** The blue corners that mark the open row of a list. The row is positioned; the corners are decoration. */
export function ChatCornerBrackets() {
  const corner = "border-chat-blue pointer-events-none absolute size-1.5";
  return (
    <>
      <span aria-hidden className={cn(corner, "top-0 left-0 border-t-[1.5px] border-l-[1.5px]")} />
      <span aria-hidden className={cn(corner, "top-0 right-0 border-t-[1.5px] border-r-[1.5px]")} />
      <span aria-hidden className={cn(corner, "bottom-0 left-0 border-b-[1.5px] border-l-[1.5px]")} />
      <span aria-hidden className={cn(corner, "right-0 bottom-0 border-r-[1.5px] border-b-[1.5px]")} />
    </>
  );
}
