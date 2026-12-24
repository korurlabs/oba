import { MailFolder, SharedMailbox, type DraftProposal, type Mail } from "../schemas";

/** The parts most sample mails do without. */
const PLAIN_MAIL = {
  folder: MailFolder.inbox,
  mailbox: null,
  isOutgoing: false,
  isUnread: false,
  needsAnswer: false,
  answer: null,
  isAutomatic: false,
  summary: null,
  attachment: null,
  preparedReply: null,
  invitation: null,
  block: null,
  hasTicket: false,
} satisfies Partial<Mail>;

/** The mail AI writes in the sample. */
export const SAMPLE_PROPOSAL: DraftProposal = {
  to: "mert@korur.example",
  subject: "Proposal for Ege Medikal",
  text: "Hi Mert,\n\nThanks for the notes on Ege Medikal. Can you send me the proposal with the yearly invoice by Thursday?\n\nKind regards,\nAyla",
};

/**
 * The mail Mail shows until it is connected to a mail server. The people,
 * companies and addresses are invented; `.example` never reaches anyone.
 */
export const SAMPLE_MAILS: readonly Mail[] = [
  {
    ...PLAIN_MAIL,
    id: "atlas-sla",
    contact: {
      name: "Selin Aksoy",
      organization: "Atlas Lojistik",
      address: "selin@atlaslojistik.example",
    },
    date: "2026-12-22T10:42:00+03:00",
    subject: "SLA appendix before go-live",
    preview: "Wants the signed appendix by Wednesday",
    needsAnswer: true,
    hasTicket: true,
    text: "Hi Ayla,\n\nThank you for the new terms. Our board approved them this morning, so we are ready to sign for 2027.\n\nCould you send the signed SLA appendix by Wednesday? Our legal team wants it on file before we go live. Can you also confirm that 4 January still works on your side?\n\nBest regards, Selin",
    summary: {
      text: "Selin wants the signed SLA appendix by Wednesday, and asks if the go-live on 4 January still stands.",
      links: [
        { label: "Atlas Lojistik in Relations", app: "otak" },
        { label: "KAZ-212 Atlas go-live", app: "kazan" },
      ],
    },
    attachment: { name: "Board approval.pdf", isSavedToDrive: false },
    preparedReply: {
      texts: {
        normal:
          "Hi Selin,\nThe signed SLA appendix is attached. Monday 4 January still stands. Kerem finishes the network check today and I will confirm it tomorrow.\nKind regards, Ayla",
        shorter:
          "Hi Selin,\nThe signed appendix is attached, and 4 January still stands.\nKind regards, Ayla",
        turkish:
          "Merhaba Selin,\nİmzalı SLA eki ektedir. 4 Ocak Pazartesi geçerli. Kerem ağ kontrolünü bugün tamamlıyor, yarın size teyit edeceğim.\nSaygılarımla, Ayla",
      },
      attachment: "SLA appendix 2027, signed.pdf",
    },
  },
  {
    ...PLAIN_MAIL,
    id: "access-review",
    contact: { name: "Deniz Kaya", organization: null, address: "deniz@korur.example" },
    date: "2026-12-22T09:58:00+03:00",
    subject: "Invitation: quarterly access review",
    preview: "Invites you for Thursday at 10:00",
    isUnread: true,
    needsAnswer: true,
    text: "Hi all,\n\nI planned the access review for Thursday at 10:00. We go through the admin roles and the devices that failed a check this quarter.\n\nPlease look at your own list before the meeting.\n\nDeniz",
    invitation: {
      startsAt: "2026-12-24T10:00:00+03:00",
      endsAt: "2026-12-24T11:00:00+03:00",
      isFree: true,
    },
  },
  {
    ...PLAIN_MAIL,
    id: "marmara-vpn",
    mailbox: SharedMailbox.info,
    contact: {
      name: "Burak Öztürk",
      organization: "Marmara Tekstil",
      address: "burak@marmaratekstil.example",
    },
    date: "2026-12-22T09:15:00+03:00",
    subject: "VPN drops every afternoon",
    preview: "Reports a VPN problem since Friday",
    isUnread: true,
    needsAnswer: true,
    text: "Hello,\n\nSince Friday our remote colleagues lose the VPN connection every afternoon around 15:00. It comes back after ten minutes.\n\nCan someone look at this today?\n\nBurak",
    summary: {
      text: "Since Friday, remote staff at Marmara Tekstil lose their VPN connection around 15:00. There is no ticket for this yet.",
      links: [{ label: "Marmara Tekstil in Relations", app: "otak" }],
    },
    preparedReply: {
      texts: {
        normal:
          "Hi Burak,\nThank you for the report. We are looking into the VPN drops and I will send you a first finding today.\nKind regards, Ayla",
        shorter: "Hi Burak,\nWe are on it. You hear from us today.\nKind regards, Ayla",
        turkish:
          "Merhaba Burak,\nBildiriminiz için teşekkürler. VPN kesintilerini inceliyoruz, ilk bulguyu bugün size ileteceğim.\nSaygılarımla, Ayla",
      },
      attachment: null,
    },
  },
  {
    ...PLAIN_MAIL,
    id: "release-notes",
    contact: { name: "Elif Şahin", organization: null, address: "elif@korur.example" },
    date: "2026-12-22T08:40:00+03:00",
    subject: "Can you approve the release notes?",
    preview: "Asks for your approval today",
    needsAnswer: true,
    text: "Hi Ayla,\n\nI changed two lines in the release notes since yesterday: the upgrade step and the contact address.\n\nIf you agree, I publish them this afternoon.\n\nElif",
    summary: {
      text: "Elif changed two lines in the release notes and wants to publish them this afternoon.",
      links: [{ label: "Release notes in Drive", app: "drive" }],
    },
    preparedReply: {
      texts: {
        normal:
          "Hi Elif,\nBoth changes look good to me. You can publish the release notes this afternoon.\nAyla",
        shorter: "Hi Elif,\nApproved, go ahead.\nAyla",
        turkish:
          "Merhaba Elif,\nİki değişiklik de uygun. Sürüm notlarını bugün öğleden sonra yayınlayabilirsin.\nAyla",
      },
      attachment: null,
    },
  },
  {
    ...PLAIN_MAIL,
    id: "atlas-network",
    contact: { name: "Kerem Aydın", organization: null, address: "kerem@korur.example" },
    date: "2026-12-22T08:12:00+03:00",
    subject: "Atlas network check",
    preview: "Is halfway, finishes today",
    text: "Hi Ayla,\n\nThe network check for Atlas is halfway. I expect to finish it today.\n\nKerem",
  },
  {
    ...PLAIN_MAIL,
    id: "contracts-ending",
    mailbox: SharedMailbox.sales,
    contact: { name: "Relations", organization: null, address: "noreply@korur.example" },
    date: "2026-12-22T08:00:00+03:00",
    subject: "Two contracts end in January",
    preview: "Marmara Tekstil and Ege Medikal",
    isAutomatic: true,
    text: "Two contracts end within the next 45 days.\n\nMarmara Tekstil ends on 15 January 2027. Ege Medikal ends on 31 January 2027.",
  },
  {
    ...PLAIN_MAIL,
    id: "ege-call",
    mailbox: SharedMailbox.sales,
    contact: { name: "Mert Yıldız", organization: null, address: "mert@korur.example" },
    date: "2026-12-21T15:20:00+03:00",
    subject: "Call with Ege Medikal",
    preview: "They want one yearly invoice",
    text: "Hi Ayla,\n\nGood call with Ege Medikal. They want to renew, with one yearly invoice from January instead of monthly ones.\n\nI will prepare the proposal.\n\nMert",
  },
  {
    ...PLAIN_MAIL,
    id: "mac-update",
    contact: { name: "Admin", organization: null, address: "noreply@korur.example" },
    date: "2026-12-21T09:00:00+03:00",
    subject: "Your Mac needs an update",
    preview: "Install it before Friday",
    isAutomatic: true,
    text: "Your Mac is missing the latest macOS security update.\n\nInstall it before Friday. After that, Korur apps ask you to update before you can sign in.",
  },
  {
    ...PLAIN_MAIL,
    id: "new-terms",
    folder: MailFolder.sent,
    isOutgoing: true,
    contact: {
      name: "Selin Aksoy",
      organization: "Atlas Lojistik",
      address: "selin@atlaslojistik.example",
    },
    date: "2026-12-18T16:05:00+03:00",
    subject: "New terms for 2027",
    preview: "The new terms are attached",
    text: "Hi Selin,\n\nThanks for the call. The new terms for 2027 are attached, with the four hour response time added.\n\nKind regards, Ayla",
  },
  {
    ...PLAIN_MAIL,
    id: "fake-atlas",
    folder: MailFolder.blocked,
    contact: {
      name: "Fake Atlas Lojistik",
      organization: null,
      address: "finance@atlaslojistlk.example",
    },
    date: "2026-12-22T07:31:00+03:00",
    subject: "Our bank account has changed",
    preview: "Copies the address of a customer",
    isAutomatic: true,
    text: "Dear customer,\n\nOur bank account has changed. Please pay the December invoice to the new account.",
    block: {
      title: "This mail is not from Atlas Lojistik",
      text: "It asks you to pay the December invoice to a new bank account. One letter in the address is different.",
      trusted: { label: "Address you know", start: "atlaslojist", different: "i", end: "k" },
      received: { label: "Address in this mail", start: "atlaslojist", different: "l", end: "k" },
      reasons: [
        "The address was created two days ago. Atlas has used the same one since 2024.",
        "The bank account does not match the one in Relations.",
        "The same mail went to you, info and sales within one minute.",
      ],
    },
  },
  {
    ...PLAIN_MAIL,
    id: "fake-parcel",
    folder: MailFolder.blocked,
    contact: { name: "Parcel notice", organization: null, address: "notice@parcel.example" },
    date: "2026-12-22T02:14:00+03:00",
    subject: "Your parcel is waiting",
    preview: "Links to a fake sign-in page",
    isAutomatic: true,
    text: "Your parcel is waiting. Sign in to confirm the delivery.",
    block: {
      title: "This link wants your Korur password",
      text: "It opens a copy of the Korur sign-in page on another address.",
      trusted: { label: "Real sign-in page", start: "auth.kor", different: "u", end: "r" },
      received: { label: "Page in this mail", start: "auth.kor", different: "v", end: "r" },
      reasons: [
        "The page shows our logo, but the address is not ours.",
        "No order or delivery matches this notice.",
      ],
    },
  },
  {
    ...PLAIN_MAIL,
    id: "fake-invoice",
    folder: MailFolder.blocked,
    contact: { name: "Unknown sender", organization: null, address: "fatura@unknown.example" },
    date: "2026-12-21T11:47:00+03:00",
    subject: "Fatura",
    preview: "Attachment runs a program",
    isAutomatic: true,
    text: "The invoice is attached.",
    block: {
      title: "The attached invoice is not a PDF",
      text: "The file starts a download when someone opens it.",
      trusted: { label: "What it looks like", start: "fatura.", different: "pdf", end: "" },
      received: { label: "What it really is", start: "fatura.", different: "xlsm", end: "" },
      reasons: [
        "The file shows a PDF icon, but it is a workbook that can run a program.",
        "Nobody at Korur has had mail from this sender before.",
      ],
    },
  },
];
