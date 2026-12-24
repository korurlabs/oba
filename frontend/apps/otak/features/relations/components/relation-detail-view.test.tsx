import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { RelationDetail } from "../schemas";

// The relation page with its real heading, notes and messages. The queries, the
// role, the router, the form and the cards that read their own data are stand-ins.
const RELATION: RelationDetail = {
  id: "rel-1",
  name: "Acme BV",
  type: "CUSTOMER",
  stage: "DIRECT",
  website: null,
  sector: null,
  size: null,
  registrationNumber: null,
  vatNumber: null,
  street: null,
  postalCode: null,
  city: null,
  country: null,
  source: null,
  expectedValue: null,
  owner: null,
  icpId: null,
  eventId: null,
  campaignId: null,
  notes: "Met at the fair",
  createdAt: "2026-12-01T09:00:00Z",
  updatedAt: "2026-12-02T09:00:00Z",
};
const idleMutation = { isPending: false, mutate: () => undefined };

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualMentions = { ...(await import("@oba/shared/features/mentions")) };
const actualRoles = { ...(await import("@/hooks/use-is-organization-admin")) };
const actualRelations = { ...(await import("../hooks/use-relations")) };
const actualContacts = { ...(await import("@/features/contacts/components/contacts-card")) };
const actualOutreaches = { ...(await import("@/features/outreaches/components/outreaches-card")) };
const actualAttachments = { ...(await import("./relation-attachments-card")) };
const actualForm = { ...(await import("./relation-form")) };
const actualTypeActions = { ...(await import("./relation-type-actions")) };

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
}));
mock.module("@oba/shared/features/mentions", () => ({
  ...actualMentions,
  MentionedInPanel: ({ type, id }: { type: string; id: string }) => (
    <div data-mentioned-in={`${type}:${id}`} />
  ),
}));
mock.module("@/hooks/use-is-organization-admin", () => ({
  ...actualRoles,
  useIsOrganizationAdmin: () => false,
}));
mock.module("../hooks/use-relations", () => ({
  ...actualRelations,
  useRelation: () => ({ data: { data: RELATION }, isError: false, error: null }),
  useUpdateRelation: () => idleMutation,
  useDeleteRelation: () => idleMutation,
}));
mock.module("@/features/contacts/components/contacts-card", () => ({
  ...actualContacts,
  ContactsCard: () => null,
}));
mock.module("@/features/outreaches/components/outreaches-card", () => ({
  ...actualOutreaches,
  OutreachesCard: () => null,
}));
mock.module("./relation-attachments-card", () => ({
  ...actualAttachments,
  RelationAttachmentsCard: () => null,
}));
mock.module("./relation-form", () => ({ ...actualForm, RelationForm: () => null }));
mock.module("./relation-type-actions", () => ({
  ...actualTypeActions,
  RelationTypeActions: () => null,
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/mentions", () => actualMentions);
  mock.module("@/hooks/use-is-organization-admin", () => actualRoles);
  mock.module("../hooks/use-relations", () => actualRelations);
  mock.module("@/features/contacts/components/contacts-card", () => actualContacts);
  mock.module("@/features/outreaches/components/outreaches-card", () => actualOutreaches);
  mock.module("./relation-attachments-card", () => actualAttachments);
  mock.module("./relation-form", () => actualForm);
  mock.module("./relation-type-actions", () => actualTypeActions);
});

const { RelationDetailView } = await import("./relation-detail-view");

describe("RelationDetailView", () => {
  test("shows what mentions the relation below its notes", () => {
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <RelationDetailView relationId="rel-1" />
      </NextIntlClientProvider>
    );
    const notes = html.indexOf("Met at the fair");
    expect(notes).toBeGreaterThan(-1);
    expect(html.indexOf('data-mentioned-in="RELATION:rel-1"')).toBeGreaterThan(notes);
  });
});
