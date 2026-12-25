"use client";

import { forwardRef, type ComponentProps, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import {
  closestCenter,
  DndContext,
  KeyboardSensor,
  PointerSensor,
  useDroppable,
  useSensor,
  useSensors,
  type Announcements,
  type DragEndEvent,
  type UniqueIdentifier,
} from "@dnd-kit/core";
import {
  SortableContext,
  sortableKeyboardCoordinates,
  useSortable,
  verticalListSortingStrategy,
} from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { ChevronRight, GripVertical, Hash, Pencil, Volume2 } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Badge } from "@oba/ui/sky/badge";
import { HoverPrefetchLink } from "@/components/layout/hover-prefetch-link";
import { VoiceParticipantList } from "@/features/voice/components/voice-participant-list";
import { useVoiceSession } from "@/features/voice/components/voice-session-provider";
import { useChatOpenChannelId } from "../hooks/use-chat-channels";
import { useUpdateChatSpaceLayout } from "../hooks/use-chat-space-mutations";
import { useChatCollapsedSpaceGroups } from "../hooks/use-chat-spaces";
import { chatChannelUnreadById, useChatUnread } from "../hooks/use-mark-read";
import { chatChannelPath } from "../lib/chat-route";
import { chatSpaceSections } from "../lib/chat-space";
import {
  applyChatSpaceLayout,
  CHAT_LAYOUT_TOP,
  chatLayoutGroupId,
  chatSpaceLayout,
  moveInChatSpaceLayout,
} from "../lib/chat-space-layout";
import {
  CHAT_UNREAD_CAP,
  ChatChannelType,
  type ChatChannelResponse,
  type ChatConversationUnreadResponse,
  type ChatSpaceGroup,
  type ChatSpaceResponse,
} from "../schemas";

/** A click on a handle opens nothing; a drag starts after this many pixels. */
const DRAG_ACTIVATION_DISTANCE_PX = 6;

/**
 * A space's channels in the shared order the admins set: the ungrouped ones
 * on top, then each space group, which the reader opens and closes (the
 * choice follows them to every device). A closed group still shows its open
 * channel. A voice channel lists who is in its call under it and joins the
 * call on a click. OWNER and ADMIN rename or delete a group from its heading,
 * and drag channels and groups by their handles (or move them with the
 * keyboard) to change the layout for everyone; the move shows at once and
 * the whole layout is saved in one call.
 */
export function ChatSpaceGroups({
  space: savedSpace,
  channels: savedChannels,
  onNavigate,
  onEditGroup,
}: {
  space: ChatSpaceResponse;
  channels: readonly ChatChannelResponse[];
  onNavigate: () => void;
  /** OWNER and ADMIN only: renames or deletes a group. Given, the layout can be dragged too. */
  onEditGroup?: (group: ChatSpaceGroup) => void;
}) {
  const t = useTranslations("chat.spaces");
  const { collapsed, toggle } = useChatCollapsedSpaceGroups();
  const { data: unread } = useChatUnread();
  const unreadById = chatChannelUnreadById(unread);
  const activeId = useChatOpenChannelId();
  const { channel: voiceChannel } = useVoiceSession();
  const saveLayout = useUpdateChatSpaceLayout();
  const editable = !!onEditGroup;
  // The next move starts from the saved layout with its new versions, so it waits for the save.
  const canDrag = editable && !saveLayout.isPending;
  // The layout being saved shows until the refetch after the save brings the server's.
  const saving =
    saveLayout.isPending && saveLayout.variables?.spaceId === savedSpace.id
      ? saveLayout.variables
      : null;
  const { space, channels } = saving
    ? applyChatSpaceLayout(savedSpace, savedChannels, saving.layout)
    : { space: savedSpace, channels: savedChannels };
  const sections = chatSpaceSections(space, channels);
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: DRAG_ACTIVATION_DISTANCE_PX } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates })
  );

  if (sections.every((section) => section.channels.length === 0 && !section.group)) {
    return <p className="text-muted-foreground px-2 py-2 text-xs">{t("empty")}</p>;
  }

  // Null when the drop changes nothing, which a screen reader then hears too.
  const layoutAfter = ({ active, over }: Pick<DragEndEvent, "active" | "over">) =>
    over && canDrag
      ? moveInChatSpaceLayout(
          chatSpaceLayout(space, channels),
          String(active.id),
          String(over.id)
        )
      : null;
  const onDragEnd = (event: DragEndEvent) => {
    const layout = layoutAfter(event);
    if (layout) saveLayout.mutate({ spaceId: space.id, layout });
  };

  // What a screen reader hears while a channel or group moves, in the reader's language.
  const nameOf = (id: UniqueIdentifier) => {
    if (id === CHAT_LAYOUT_TOP) return t("layout.top");
    const group = space.groups.find((candidate) => chatLayoutGroupId(candidate.id) === id);
    return group?.name ?? channels.find((channel) => channel.id === id)?.name ?? "";
  };
  const announcements: Announcements = {
    onDragStart: ({ active }) => t("layout.picked", { name: nameOf(active.id) }),
    onDragOver: ({ active, over }) =>
      over ? t("layout.over", { name: nameOf(active.id), target: nameOf(over.id) }) : undefined,
    onDragEnd: ({ active, over }) =>
      over && layoutAfter({ active, over })
        ? t("layout.dropped", { name: nameOf(active.id), target: nameOf(over.id) })
        : t("layout.cancelled", { name: nameOf(active.id) }),
    onDragCancel: ({ active }) => t("layout.cancelled", { name: nameOf(active.id) }),
  };

  const rows = (list: ChatChannelResponse[]) => (
    <SortableContext
      items={list.map((channel) => channel.id)}
      strategy={verticalListSortingStrategy}
    >
      {list.map((channel) => (
        <ChannelRow
          key={channel.id}
          channel={channel}
          active={channel.id === activeId || channel.id === voiceChannel?.id}
          unread={unreadById.get(channel.id)}
          editable={editable}
          canDrag={canDrag}
          onNavigate={onNavigate}
        />
      ))}
    </SortableContext>
  );

  const groups = sections.flatMap(({ group, channels: list }) => (group ? [{ group, list }] : []));
  const top = sections[0]?.group ? [] : (sections[0]?.channels ?? []);

  return (
    <DndContext
      sensors={sensors}
      collisionDetection={closestCenter}
      onDragEnd={onDragEnd}
      accessibility={{
        announcements,
        screenReaderInstructions: { draggable: t("layout.instructions") },
      }}
    >
      <div
        aria-label={t("channelsLabel", { name: space.name })}
        role="group"
        className="flex flex-col gap-3 py-2"
      >
        {(top.length > 0 || editable) && <TopList editable={editable} canDrag={canDrag}>{rows(top)}</TopList>}
        <SortableContext
          items={groups.map(({ group }) => chatLayoutGroupId(group.id))}
          strategy={verticalListSortingStrategy}
        >
          {groups.map(({ group, list }) => {
            const open = !collapsed.has(group.id);
            const shown = open ? list : list.filter((channel) => channel.id === activeId);
            return (
              <GroupSection
                key={group.id}
                group={group}
                editable={editable}
                canDrag={canDrag}
                heading={
                  <>
                    <button
                      type="button"
                      aria-expanded={open}
                      onClick={() => void toggle(group.id)}
                      className="text-muted-foreground hover:text-foreground flex min-w-0 flex-1 items-center gap-1 px-1 py-0.5 text-[11px] font-semibold tracking-wide uppercase"
                    >
                      <ChevronRight
                        className={cn("size-3 shrink-0 transition-transform", open && "rotate-90")}
                      />
                      <span className="truncate">{group.name}</span>
                    </button>
                    {onEditGroup && (
                      <button
                        type="button"
                        aria-label={t("changeGroup", { name: group.name })}
                        onClick={() => onEditGroup(group)}
                        className="text-muted-foreground hover:text-foreground flex size-5 shrink-0 items-center justify-center opacity-0 group-hover/heading:opacity-100 focus-visible:opacity-100 pointer-coarse:opacity-100"
                      >
                        <Pencil className="size-3" />
                      </button>
                    )}
                  </>
                }
              >
                <ul className="mt-0.5 flex flex-col gap-px">{rows(shown)}</ul>
              </GroupSection>
            );
          })}
        </SortableContext>
      </div>
    </DndContext>
  );
}

/** The ungrouped channels; for OWNER and ADMIN also the drop target that takes a channel out of its group. */
function TopList({
  editable,
  canDrag,
  children,
}: {
  editable: boolean;
  canDrag: boolean;
  children: ReactNode;
}) {
  const { setNodeRef, isOver } = useDroppable({ id: CHAT_LAYOUT_TOP, disabled: !canDrag });
  return (
    <ul
      ref={setNodeRef}
      className={cn(
        "flex flex-col gap-px",
        editable && "min-h-2 rounded-md",
        isOver && "bg-sidebar-accent/50"
      )}
    >
      {children}
    </ul>
  );
}

/**
 * A group: its heading and its channel list. For OWNER and ADMIN the heading
 * has a handle that moves the group, and the whole group takes a dropped
 * channel, also while it is closed.
 */
function GroupSection({
  group,
  editable,
  canDrag,
  heading,
  children,
}: {
  group: ChatSpaceGroup;
  editable: boolean;
  canDrag: boolean;
  heading: ReactNode;
  children: ReactNode;
}) {
  const t = useTranslations("chat.spaces");
  const {
    attributes,
    listeners,
    setNodeRef,
    setActivatorNodeRef,
    transform,
    transition,
    isDragging,
    isOver,
  } = useSortable({ id: chatLayoutGroupId(group.id), disabled: !canDrag });
  return (
    <section
      ref={setNodeRef}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={cn(
        "rounded-md",
        isDragging && "relative z-10 opacity-70",
        isOver && "bg-sidebar-accent/50"
      )}
    >
      <div className="group/heading flex items-center">
        {editable && (
          <DragHandle
            ref={setActivatorNodeRef}
            label={t("layout.move", { name: group.name })}
            {...attributes}
            {...listeners}
          />
        )}
        {heading}
      </div>
      {children}
    </section>
  );
}

const DragHandle = forwardRef<HTMLButtonElement, ComponentProps<"button"> & { label: string }>(
  function DragHandle({ label, className, ...props }, ref) {
    return (
      <button
        ref={ref}
        type="button"
        aria-label={label}
        title={label}
        className={cn(
          "text-muted-foreground hover:text-foreground flex size-5 shrink-0 cursor-grab touch-none items-center justify-center opacity-0 group-hover/heading:opacity-100 group-hover/row:opacity-100 focus-visible:opacity-100 pointer-coarse:opacity-100 aria-disabled:cursor-default",
          className
        )}
        {...props}
      >
        <GripVertical className="size-3" />
      </button>
    );
  }
);

function ChannelRow({
  channel,
  active,
  unread,
  editable,
  canDrag,
  onNavigate,
}: {
  channel: ChatChannelResponse;
  active: boolean;
  unread: ChatConversationUnreadResponse | undefined;
  /** OWNER and ADMIN: the row has a handle that moves it. */
  editable: boolean;
  /** False while a move is being saved; the handle stays in place. */
  canDrag: boolean;
  onNavigate: () => void;
}) {
  const t = useTranslations("chat.channels");
  const tSpaces = useTranslations("chat.spaces");
  // Only the handle starts a drag, so the row's link keeps its click and its tab stop.
  const {
    attributes,
    listeners,
    setNodeRef,
    setActivatorNodeRef,
    transform,
    transition,
    isDragging,
  } = useSortable({
    id: channel.id,
    disabled: !canDrag,
  });
  const { join } = useVoiceSession();
  const voice = channel.type === ChatChannelType.VOICE;
  const Icon = voice ? Volume2 : Hash;
  const count = unread?.unread ?? 0;
  const mentions = unread?.mentionCount ?? 0;
  const shown = count >= CHAT_UNREAD_CAP ? `${CHAT_UNREAD_CAP - 1}+` : String(count);
  let countLabel: string | undefined;
  if (mentions > 0) countLabel = t("unreadMentions", { count: shown, mentions });
  else if (count > 0) countLabel = t("unread", { count: shown });

  const rowClass = cn(
    "flex h-8 items-center gap-2 rounded-md px-2 text-sm",
    active ? "bg-sidebar-accent text-foreground font-medium" : "text-muted-foreground hover:bg-sidebar-accent hover:text-foreground",
    count > 0 && !active && "text-foreground font-semibold",
  );
  const content = (
    <>
      <Icon className="size-4 shrink-0" />
      <span className="min-w-0 flex-1 truncate">
        {channel.name}
        {countLabel && <span className="sr-only">, {countLabel}</span>}
      </span>
      {count > 0 && (
        <Badge
          aria-hidden
          variant={mentions > 0 ? "destructive" : "secondary"}
          className="h-4 min-w-4 shrink-0 justify-center px-1 py-0 font-mono text-[10px] tabular-nums"
        >
          {shown}
        </Badge>
      )}
    </>
  );

  return (
    <li
      ref={setNodeRef}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={cn("group/row relative", isDragging && "z-10 opacity-70")}
    >
      <div className="flex items-center">
        {editable && (
          <DragHandle
            ref={setActivatorNodeRef}
            label={tSpaces("layout.move", { name: channel.name })}
            {...attributes}
            {...listeners}
          />
        )}
        <HoverPrefetchLink
          href={chatChannelPath(channel)}
          aria-current={active ? "page" : undefined}
          title={voice ? t("joinVoice", { name: channel.name }) : undefined}
          className={cn(rowClass, "min-w-0 flex-1")}
          onClick={() => {
            if (voice) join(channel);
            onNavigate();
          }}
        >
          {content}
        </HoverPrefetchLink>
      </div>
      {voice && (
        <VoiceParticipantList channelId={channel.id} channelName={channel.name} className="pl-6" />
      )}
    </li>
  );
}
