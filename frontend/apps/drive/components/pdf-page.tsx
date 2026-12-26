import { cn } from "@/lib/utils";

/**
 * What the browser's PDF viewer is asked to leave out: its bar and its list
 * of pages, with the page as wide as the frame. Chrome, Edge and Safari take
 * these from the part of the address after "#", which never reaches storage,
 * so the signature of the link still holds. Firefox keeps its bar.
 */
const VIEWER_OPTIONS = "#toolbar=0&navpanes=0&view=FitH";

/**
 * A stored PDF as a white sheet on the surface around it, in the browser's
 * own viewer. The sheet stays just under the height of an A4 page of its width, as the
 * viewer fills the space below a page with a dark surface; the next pages
 * scroll inside it. The frame reaches a few pixels over the sheet on every
 * side, which cuts off the dark edge the viewer draws around a page.
 */
export function PdfPage({
  url,
  title,
  className,
}: {
  /** The signed link, which storage serves inline. */
  url: string;
  title: string;
  /** The most the sheet may take, such as the height of its dialog. */
  className?: string;
}) {
  return (
    <div
      className={cn(
        "relative aspect-[210/295] w-full max-w-[640px] self-start overflow-hidden rounded-t-lg border border-b-0 bg-white shadow-(--paper-shadow)",
        className
      )}
    >
      <iframe
        src={`${url}${VIEWER_OPTIONS}`}
        title={title}
        className="absolute -inset-x-[6px] -top-[5px] h-[calc(100%+15px)] w-[calc(100%+12px)] max-w-none"
      />
    </div>
  );
}
