/** Ids are made by the mail server, so they are escaped before they become part of a path. */
const mail = (mailId: string) => `/mail/messages/${encodeURIComponent(mailId)}`;
const file = (mailId: string, fileId: string) =>
  `${mail(mailId)}/attachments/${encodeURIComponent(fileId)}`;

/** Endpoints only Mail calls. The current user (`/users/me`) lives in `@oba/shared`. */
export const API_ROUTES = {
  mails: {
    counts: "/mail/counts",
    list: "/mail/messages",
    send: "/mail/messages",
    detail: mail,
    move: (mailId: string) => `${mail(mailId)}/move`,
    read: (mailId: string) => `${mail(mailId)}/read`,
    reply: (mailId: string) => `${mail(mailId)}/reply`,
    invitationAnswer: (mailId: string) => `${mail(mailId)}/invitation-answer`,
    drafts: "/mail/drafts",
    undo: "/mail/undo",
  },
  attachments: {
    upload: "/mail/attachments",
    download: file,
    saveToDrive: (mailId: string, fileId: string) => `${file(mailId, fileId)}/drive`,
  },
  calendar: { events: "/mail/calendar/events" },
} as const;
