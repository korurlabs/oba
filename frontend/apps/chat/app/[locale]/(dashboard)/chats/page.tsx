import { redirect } from "next/navigation";
import { appUrl } from "@oba/shared/constants/apps";

/** Sends the reader to the channels in Kazan, the only app that shows them so far. */
export default function ChatsPage() {
  redirect(`${appUrl("kazan")}/chats`);
}
