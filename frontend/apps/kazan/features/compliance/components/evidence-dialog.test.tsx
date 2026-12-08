import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { SelectOption } from "@oba/shared/features/form";
import en from "@/locales/en.json";
import type { BackupRunListParams, BackupRunListResponse } from "@/features/backups/schemas";
import type { EvidenceDetailResponse, EvidenceListResponse } from "../schemas";

// The backup run picker of the evidence dialog: what it asks the server for
// and how it labels each run. The dialog shell, the other hooks and the
// select (a portal that needs a browser) are stand-ins; the dialog, its form
// and the messages are real. The select lists its options in place.
let runParams: BackupRunListParams | undefined;
let runs: BackupRunListResponse[];
let pickerOptions: Record<string, SelectOption[]>;

const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const actualBackups = { ...(await import("@/features/backups/hooks/use-backups")) };
const actualEvidence = { ...(await import("../hooks/use-evidence")) };
const actualControls = { ...(await import("../hooks/use-controls")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, mutate: () => undefined });

mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("@oba/shared/features/form", () => ({
  ...actualForm,
  SelectField: ({ name, options }: { name: string; options: SelectOption[] }) => {
    pickerOptions[name] = options;
    return (
      <ul data-field={name}>
        {options.map((option: SelectOption) => (
          <li key={option.value}>{option.label}</li>
        ))}
      </ul>
    );
  },
}));
mock.module("@/features/backups/hooks/use-backups", () => ({
  ...actualBackups,
  useBackupRuns: (params: BackupRunListParams) => {
    runParams = params;
    return {
      isPending: false,
      isError: false,
      isFetching: false,
      refetch: () => undefined,
      data: { data: runs },
    };
  },
}));
mock.module("../hooks/use-evidence", () => ({
  ...actualEvidence,
  useCreateEvidence: idleMutation,
  useUpdateEvidence: idleMutation,
  useEvidenceDetail: () => ({
    isPending: false,
    isError: false,
    isFetching: false,
    refetch: () => undefined,
    data: { data: detail },
  }),
}));
mock.module("../hooks/use-controls", () => ({
  ...actualControls,
  useControls: () => ({
    isPending: false,
    isError: false,
    isFetching: false,
    refetch: () => undefined,
    data: { data: [] },
  }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("@/features/backups/hooks/use-backups", () => actualBackups);
  mock.module("../hooks/use-evidence", () => actualEvidence);
  mock.module("../hooks/use-controls", () => actualControls);
});

const { EvidenceDialog } = await import("./evidence-dialog");

const row: EvidenceListResponse = {
  id: "e-1",
  key: "KEVD-07",
  number: 7,
  title: "Restore test",
  description: null,
  type: "BACKUP_RUN",
  pullRequestId: null,
  pullRequestTitle: null,
  pullRequestNumber: null,
  pullRequestRepository: null,
  ticketId: null,
  ticketKey: null,
  ticketTitle: null,
  backupRunId: null,
  backupRunName: null,
  backupRunCompletedAt: null,
  collectedAt: "2026-11-01",
  collectedById: null,
  collectedByFirstName: null,
  collectedByLastName: null,
  validUntil: null,
  controls: [],
  updatedById: null,
  updatedByFirstName: null,
  updatedByLastName: null,
  createdAt: "2026-11-25T08:30:00Z",
  updatedAt: "2026-11-25T08:30:00Z",
};
let detail: EvidenceDetailResponse;

function run(overrides: Partial<BackupRunListResponse>): BackupRunListResponse {
  return {
    id: "r1",
    sourceId: "s1",
    externalName: "job-0001",
    startedBy: "SCHEDULED",
    status: "COMPLETED",
    startedAt: "2026-12-08T04:00:00Z",
    finishedAt: "2026-12-08T04:07:00Z",
    durationSeconds: 420,
    errorCode: null,
    syncedAt: "2026-12-08T12:16:00Z",
    ...overrides,
  };
}

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <EvidenceDialog evidence={row} open onOpenChange={() => undefined} />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  runParams = undefined;
  runs = [];
  pickerOptions = {};
  detail = { ...row, controlIds: [], version: 1 };
});

describe("EvidenceDialog backup run picker", () => {
  test("asks the server for completed runs only, newest start first", () => {
    render();
    expect(runParams?.status).toBe("COMPLETED");
    expect(runParams?.sortBy).toBe("startedAt");
    expect(runParams?.sortDirection).toBe("desc");
    expect(runParams?.page).toBe(1);
    expect(runParams?.amount).toBe(50);
  });

  test("never asks for a failed, running or unfiltered list", () => {
    render();
    expect(runParams?.status).not.toBe("FAILED");
    expect(runParams?.status).not.toBe("IN_PROGRESS");
    expect(runParams?.status).toBeDefined();
  });

  test("labels each run by its Azure job and its finish time, the start while it has none", () => {
    runs = [
      run({ id: "r1", externalName: "job-0001" }),
      run({ id: "r2", externalName: "job-0002", finishedAt: null }),
    ];
    render();
    expect(pickerOptions.backupRunId).toEqual([
      { value: "r1", label: "job-0001 · Dec 8, 2026, 04:07" },
      { value: "r2", label: "job-0002 · Dec 8, 2026, 04:00" },
    ]);
  });

  test("keeps the linked run as a choice when it is not among the latest completed runs", () => {
    detail = {
      ...detail,
      backupRunId: "old",
      backupRunName: "job-0000",
      backupRunCompletedAt: "2026-10-01T04:07:00Z",
    };
    runs = [run({ id: "r1" })];
    render();
    expect(pickerOptions.backupRunId?.map((option: SelectOption) => option.value)).toEqual([
      "old",
      "r1",
    ]);
  });
});
