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
import { ChevronDown, GripVertical, Hash, Pencil, Plus, Volume2 } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { HoverPrefetchLink } from "@/components/layout/hover-prefetch-link";
import { VoiceLiveMark, VoiceParticipantList } from "@/features/voice/components/voice-participant-list";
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
import { ChatCornerBrackets } from "./chat-corner-brackets";
import { ChatCountBadge } from "./chat-count-badge";

/** A small button of a group's heading, with a pointer target larger than its icon. */
const HEADING_TOOL =
  "text-chat-label hover:text-chat-foreground relative shrink-0 cursor-pointer place-items-center before:absolute before:-inset-1.5";
/** Shown while the heading or the row is under the pointer or holds the focus, and always on a touch screen. */
const HEADING_ON_DEMAND =
  "hidden group-hover/heading:grid group-focus-within/heading:grid pointer-coarse:grid";

/** A click on a handle opens nothing; a drag starts after this many pixels. */
const DRAG_ACTIVATION_DISTANCE_PX = 6;

/**
 * A space's channels in the shared order the admins set: the ungrouped ones
 * on top, then each space group, which the reader opens and closes (the
 * choice follows them to every device). A closed group still shows its open
 * channel. A voice channel is marked live and lists who is in its call under
 * it, and joins the call on a click. OWNER and ADMIN create a channel in a
 * group, rename or delete the group from its heading, and drag channels and groups by their handles (or move them with the
 * keyboard) to change the layout for everyone; the move shows at once and
 * the whole layout is saved in one call.
 */
export function ChatSpaceGroups({
  space: savedSpace,
  channels: savedChannels,
  onNavigate,
  onEditGroup,
  onCreateChannel,
}: {
  space: ChatSpaceResponse;
  channels: readonly ChatChannelResponse[];
  onNavigate: () => void;
  /** OWNER and ADMIN only: renames or deletes a group. Given, the layout can be dragged too. */
  onEditGroup?: (group: ChatSpaceGroup) => void;
  /** OWNER and ADMIN only: creates a channel in a group. */
  onCreateChannel?: (group: ChatSpaceGroup) => void;
}) {
  const t = useTranslations("chat.spaces");
  const { collapsed, toggle } = useChatCollapsedSpaceGroups();
  const { data: unread } = useChatUnread();
  const unreadById = chatChannelUnreadById(unread);
  const activeId = useChatOpenChannelId();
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
    return <p className="text-chat-muted px-2 py-2 text-xs">{t("empty")}</p>;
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

  const rows = (list: ChatChannelResponse[], showPeople = true) => (
    <SortableContext
      items={list.map((channel) => channel.id)}
      strategy={verticalListSortingStrategy}
    >
      {list.map((channel) => (
        <ChannelRow
          key={channel.id}
          channel={channel}
          active={channel.id === activeId}
          unread={unreadById.get(channel.id)}
          editable={editable}
          canDrag={canDrag}
          showPeople={showPeople}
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
        className="flex flex-col"
      >
        {(top.length > 0 || editable) && <TopList editable={editable} canDrag={canDrag}>{rows(top)}</TopList>}
        <SortableContext
          items={groups.map(({ group }) => chatLayoutGroupId(group.id))}
          strategy={verticalListSortingStrategy}
        >
          {groups.map(({ group, list }) => {
            const open = !collapsed.has(group.id);
            const unreadInside = list.some(
              (channel) => channel.id !== activeId && (unreadById.get(channel.id)?.unread ?? 0) > 0
            );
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
                      className={cn(
                        "hover:text-chat-foreground flex min-w-0 flex-1 cursor-pointer items-center gap-1.5 p-0.5 font-mono text-[9.5px] leading-3 tracking-[0.16em] uppercase",
                        !open && unreadInside ? "text-chat-strong" : "text-chat-label"
                      )}
                    >
                      <ChevronDown
                        strokeWidth={2.5}
                        className={cn(
                          "size-[11px] shrink-0 transition-transform duration-150",
                          !open && "-rotate-90"
                        )}
                      />
                      <span className="truncate">{group.name}</span>
                      <span aria-hidden className="bg-chat-border h-px min-w-2 flex-1" />
                    </button>
                    {onEditGroup && (
                      <button
                        type="button"
                        aria-label={t("changeGroup", { name: group.name })}
                        title={t("changeGroup", { name: group.name })}
                        onClick={() => onEditGroup(group)}
                        className={cn(HEADING_TOOL, HEADING_ON_DEMAND)}
                      >
                        <Pencil className="size-[11px]" />
                      </button>
                    )}
                    {onCreateChannel && (
                      <button
                        type="button"
                        aria-label={t("newChannelIn", { name: group.name })}
                        title={t("newChannelIn", { name: group.name })}
                        onClick={() => onCreateChannel(group)}
                        className={cn(HEADING_TOOL, "grid")}
                      >
                        <Plus className="size-[13px]" />
                      </button>
                    )}
                  </>
                }
              >
                <ul className="flex flex-col">{rows(shown, open)}</ul>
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
        "flex flex-col",
        // The empty list on top stays a target to drop a channel on, without pushing the groups down.
        editable && "min-h-2 rounded-[2px] empty:-mb-2",
        isOver && "bg-chat-active"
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
        "rounded-[2px]",
        isDragging && "relative z-10 opacity-70",
        isOver && "bg-chat-active"
      )}
    >
      <div className="group/heading flex items-center gap-1.5 px-0.5 pt-3.5 pb-[5px]">
        {editable && (
          <DragHandle
            ref={setActivatorNodeRef}
            label={t("layout.move", { name: group.name })}
            className={cn(HEADING_ON_DEMAND, "-mr-1.5")}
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
          "text-chat-label hover:text-chat-foreground shrink-0 cursor-grab touch-none place-items-center aria-disabled:cursor-default",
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
  showPeople,
  onNavigate,
}: {
  channel: ChatChannelResponse;
  active: boolean;
  unread: ChatConversationUnreadResponse | undefined;
  /** OWNER and ADMIN: the row has a handle that moves it. */
  editable: boolean;
  /** False while a move is being saved; the handle stays in place. */
  canDrag: boolean;
  /** Whether a voice channel lists the people in its call; a closed group shows the channel alone. */
  showPeople: boolean;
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
  // The open channel is being read, so it is marked as open and not as unread.
  const marked = count > 0 && !active;
  let countLabel: string | undefined;
  if (mentions > 0) countLabel = t("unreadMentions", { count: shown, mentions });
  else if (count > 0) countLabel = t("unread", { count: shown });

  return (
    <li
      ref={setNodeRef}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={cn("relative", isDragging && "z-10 opacity-70")}
    >
      <div className="group/row relative">
        {marked && (
          <span aria-hidden className="bg-chat-strong absolute top-3 -left-2 h-2 w-[3px] rounded-r-[2px]" />
        )}
        <HoverPrefetchLink
          href={chatChannelPath(channel)}
          aria-current={active ? "page" : undefined}
          title={voice ? t("joinVoice", { name: channel.name }) : undefined}
          className={cn(
            "relative flex h-8 items-center gap-2 rounded-[2px] px-2 text-[13.5px]",
            active || marked
              ? "text-chat-strong font-semibold"
              : "text-chat-muted hover:text-chat-foreground",
            active ? "bg-chat-active" : "hover:bg-chat-hover",
            // Room for the handle, so it never covers a count.
            editable && "group-focus-within/row:pr-7 group-hover/row:pr-7 pointer-coarse:pr-7"
          )}
          onClick={() => {
            if (voice) join(channel);
            onNavigate();
          }}
        >
          {active && <ChatCornerBrackets />}
          <Icon
            strokeWidth={1.7}
            className={cn("size-[15px] shrink-0", active ? "text-chat-blue" : "text-chat-label")}
          />
          <span title={channel.name} className="min-w-0 flex-1 truncate">
            {channel.name}
            {countLabel && <span className="sr-only">, {countLabel}</span>}
          </span>
          {voice && <VoiceLiveMark channelId={channel.id} />}
          {marked && mentions > 0 && <ChatCountBadge count={mentions} />}
        </HoverPrefetchLink>
        {editable && (
          <DragHandle
            ref={setActivatorNodeRef}
            label={tSpaces("layout.move", { name: channel.name })}
            className="absolute inset-y-0 right-1 hidden w-5 group-focus-within/row:grid group-hover/row:grid pointer-coarse:grid"
            {...attributes}
            {...listeners}
          />
        )}
      </div>
      {voice && showPeople && <VoiceParticipantList channelId={channel.id} channelName={channel.name} />}
    </li>
  );
}
