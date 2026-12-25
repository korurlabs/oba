"use client";

import { useMemo, useState } from "react";
import { useFormContext, useWatch, type UseFormReturn } from "react-hook-form";
import { useTranslations } from "next-intl";
import { z } from "zod";
import { FormGrid, ObaForm, SelectField } from "@oba/shared/features/form";
import { useDocumentTemplate } from "@oba/shared/features/document-templates/hooks/use-document-templates";
import { documentTemplateErrorText } from "@oba/shared/features/document-templates/lib/document-template-error";
import type { DocumentTemplateDetail } from "@oba/shared/features/document-templates/schemas";
import { applyDocumentFieldErrors } from "@oba/shared/features/documents/components/apply-document-field-errors";
import { DocumentDetailFields } from "@oba/shared/features/documents/components/document-form-fields";
import { useCreateDocument } from "@oba/shared/features/documents/hooks/use-documents";
import { useLegalEntities } from "@oba/shared/features/documents/hooks/use-legal-entities";
import {
  documentErrorText,
  documentFieldErrors,
} from "@oba/shared/features/documents/lib/document-error";
import {
  createDocumentCreateFormSchema,
  emptyDocumentCreateFormValues,
  toDocumentCreateRequest,
  type LegalEntityListItem,
} from "@oba/shared/features/documents/schemas";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Panel, PanelRow } from "@/components/panel";
import { TaskHeader } from "@/components/task-header";
import { useDocumentFolders } from "@/features/document-folders/hooks/use-document-folders";
import { documentFolderHref, folderPaths } from "@/features/document-folders/lib/folder-tree";
import { relationErrorText } from "@/features/relations/lib/relation-error";
import { useRelationOptions } from "../hooks/use-relation-options";
import { templateChoiceHref } from "../lib/document-create-link";
import { CreateSteps, type CreateStep } from "./document-create-steps";

const createSchema = (t: (key: string) => string) =>
  // An empty folder is the root of the library.
  createDocumentCreateFormSchema(t).extend({ folderId: z.string() });

type CreateValues = z.infer<ReturnType<typeof createSchema>>;

export interface DocumentCreateViewProps {
  /** The template whose files the document starts with; null starts without files. */
  templateId: string | null;
  /** The folder to file the document in, such as the one that was open. */
  folderId: string | null;
  /** The relation to preselect, such as the one the list was narrowed to. */
  relationId: string | null;
}

/**
 * Makes a document of a relation, issued by a legal entity, from a template
 * whose files the server copies, or without files. First its fields, beside
 * the template's PDF, then the folder it goes into. The new document's page
 * opens once the server has stored it.
 */
export function DocumentCreateView({ templateId, folderId, relationId }: DocumentCreateViewProps) {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const tErrors = useTranslations("errors");
  const legalEntities = useLegalEntities();
  const template = useDocumentTemplate(templateId ?? "");
  const [step, setStep] = useState<CreateStep>("fields");
  const entities = legalEntities.data?.data;
  const stored = template.data?.data ?? null;
  const templateMissing = templateId !== null && stored === null;
  const templatesHref = templateChoiceHref({ folder: folderId, relation: relationId });
  const failed =
    templateMissing && template.isError
      ? {
          title: tTemplates("loadOneError"),
          message: documentTemplateErrorText(template.error, tTemplates, "errors.loadHint"),
          retry: template.refetch,
        }
      : legalEntities.isError && entities === undefined
        ? {
            title: t("legalEntitiesLoadError"),
            message: documentErrorText(legalEntities.error, t, "errors.loadHint"),
            retry: legalEntities.refetch,
          }
        : null;

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <TaskHeader
        backHref={templateId === null ? documentFolderHref(folderId) : templatesHref}
        backLabel={t(templateId === null ? "detail.back" : "create.backToTemplates")}
        kicker={t(templateId === null ? "create.withoutTemplate" : "create.fromTemplate")}
        title={stored?.name ?? t("newTitle")}
      >
        <CreateSteps step={step} templatesHref={templatesHref} onBack={() => setStep("fields")} />
      </TaskHeader>
      {failed ? (
        <div className="p-4 sm:px-6">
          <LoadError
            title={failed.title}
            message={failed.message}
            retryLabel={tErrors("tryAgain")}
            onRetry={() => void failed.retry()}
          />
        </div>
      ) : entities === undefined || templateMissing ? (
        <div className="p-4 sm:px-6">
          <TableLoading
            label={t(templateMissing ? "create.loadingTemplate" : "loadingLegalEntities")}
          />
        </div>
      ) : entities.length === 0 ? (
        <p className="text-muted-foreground p-4 text-sm sm:px-6">{t("noLegalEntities")}</p>
      ) : (
        <CreateForm
          template={stored}
          // A template bound to a legal entity can only be used by that one.
          legalEntities={entities.filter(
            ({ id }) => !stored?.legalEntityId || id === stored.legalEntityId
          )}
          folderId={folderId}
          relationId={relationId}
          templatesHref={templatesHref}
          step={step}
          onStepChange={setStep}
        />
      )}
    </div>
  );
}

function CreateForm({
  template,
  legalEntities,
  folderId,
  relationId,
  templatesHref,
  step,
  onStepChange,
}: {
  template: DocumentTemplateDetail | null;
  legalEntities: LegalEntityListItem[];
  folderId: string | null;
  relationId: string | null;
  templatesHref: string;
  step: CreateStep;
  onStepChange: (step: CreateStep) => void;
}) {
  const t = useTranslations("documents");
  const tForm = useTranslations("documents.form");
  const router = useRouter();
  const createDocument = useCreateDocument();
  const schema = useMemo(() => createSchema(tForm), [tForm]);
  // Fixed for the visit: a template or list that loads again must not empty the form.
  const [defaults] = useState((): CreateValues => {
    const [first, second] = legalEntities;
    const empty = emptyDocumentCreateFormValues(relationId, first && !second ? first.id : null);
    return {
      ...empty,
      folderId: folderId ?? "",
      ...(template && {
        templateId: template.id,
        title: template.name,
        type: template.type,
        language: template.language,
      }),
    };
  });

  const handleSubmit = (values: CreateValues, form: UseFormReturn<CreateValues>) => {
    if (step === "fields") {
      onStepChange("place");
      return;
    }
    createDocument.mutate(toDocumentCreateRequest(values, values.folderId || null), {
      onSuccess: (response) => {
        const id = response.data?.id;
        router.push(id === undefined ? documentFolderHref(folderId) : `/documents/${id}`);
      },
      onError: (error) => {
        applyDocumentFieldErrors(form, error, t);
        // The refused fields are on the first step.
        if (Object.keys(documentFieldErrors(error, t)).length > 0) onStepChange("fields");
      },
    });
  };

  return (
    <div className="flex min-h-0 flex-1">
      <ObaForm
        schema={schema}
        defaultValues={defaults}
        onSubmit={handleSubmit}
        className="flex min-h-0 w-full shrink-0 flex-col min-[1024px]:w-[480px] min-[1024px]:border-r"
      >
        <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-auto py-4 pr-4 pl-4 sm:pl-6">
          {step === "fields" ? (
            <FieldsStep legalEntities={legalEntities} />
          ) : (
            <PlaceStep legalEntities={legalEntities} />
          )}
        </div>
        <CreateFooter
          step={step}
          isPending={createDocument.isPending}
          onBack={() => onStepChange("fields")}
        />
      </ObaForm>
      <TemplatePreview template={template} templatesHref={templatesHref} />
    </div>
  );
}

/** The fields of the form as low as the rows of the lists, over the shared fields' own height. */
const FIELDS_CLASS =
  "[&_:is(button,input)]:bg-field! [&_:is(button,input)]:h-[34px]! [&_:is(button,input)]:min-h-0! [&_:is(button,input)]:rounded-md! [&_:is(button,input)]:border! [&_:is(button,input)]:px-2.5! [&_:is(button,input)]:text-[13px]! [&_label]:text-[12.5px] [&_label]:font-normal";

function FieldsStep({ legalEntities }: { legalEntities: LegalEntityListItem[] }) {
  const t = useTranslations("documents");
  const tRelations = useTranslations("relations");
  const { control } = useFormContext<CreateValues>();
  const relationId = useWatch({ control, name: "relationId" });
  const relations = useRelationOptions(relationId || null);

  return (
    <>
      <Panel title={t("create.madeFor")} bodyClassName={FIELDS_CLASS}>
        <SelectField
          name="relationId"
          label={t("form.relation")}
          placeholder={t("form.relationPlaceholder")}
          searchPlaceholder={t("form.relationSearchPlaceholder")}
          control={control}
          options={relations.options}
          onSearchChange={relations.onSearchChange}
          isLoading={relations.isLoading}
          required
        />
        {relations.error !== null && (
          <p className="text-destructive mt-1 text-sm" role="alert">
            {relationErrorText(relations.error, tRelations, "errors.loadHint")}
          </p>
        )}
      </Panel>
      <Panel title={t("create.document")} bodyClassName={FIELDS_CLASS}>
        <FormGrid className="gap-x-3.5 gap-y-3">
          <DocumentDetailFields legalEntities={legalEntities} isPending={false} />
        </FormGrid>
      </Panel>
    </>
  );
}

/** The folder of the new document, and its fields once more before it is made. */
function PlaceStep({ legalEntities }: { legalEntities: LegalEntityListItem[] }) {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const { control, getValues } = useFormContext<CreateValues>();
  const folders = useDocumentFolders();
  const values = getValues();
  const relations = useRelationOptions(values.relationId);
  const options = useMemo(
    () => folderPaths(folders.data?.data ?? []).map(({ id, path }) => ({ value: id, label: path })),
    [folders.data?.data]
  );
  const summary: [label: string, value: string | undefined][] = [
    [t("form.relation"), relations.options.find(({ value }) => value === values.relationId)?.label],
    [t("form.legalEntity"), legalEntities.find(({ id }) => id === values.legalEntityId)?.shortName],
    [t("form.title"), values.title],
    [t("form.type"), tTemplates(`types.${values.type}`)],
    [t("form.language"), tTemplates(`languages.${values.language}`)],
  ];

  return (
    <>
      <Panel title={t("create.place")} bodyClassName={FIELDS_CLASS}>
        <SelectField
          name="folderId"
          label={t("create.folder")}
          placeholder={t("title")}
          searchPlaceholder={t("form.searchPlaceholder")}
          control={control}
          options={options}
          isLoading={folders.data === undefined && folders.isFetching}
          clearable
        />
        {folders.isError && folders.data === undefined && (
          <p className="text-destructive mt-1 text-sm" role="alert">
            {documentErrorText(folders.error, t, "errors.loadHint")}
          </p>
        )}
      </Panel>
      <Panel title={t("create.document")}>
        <dl>
          {summary.map(([label, value]) => (
            <PanelRow key={label} label={label}>
              {value}
            </PanelRow>
          ))}
        </dl>
      </Panel>
    </>
  );
}

function CreateFooter({
  step,
  isPending,
  onBack,
}: {
  step: CreateStep;
  isPending: boolean;
  onBack: () => void;
}) {
  const t = useTranslations("documents");
  const { control } = useFormContext<CreateValues>();
  const required = useWatch({ control, name: ["relationId", "legalEntityId", "title"] });
  const missing = required.filter((value) => value.trim() === "").length;

  return (
    <div className="bg-card flex min-h-16 shrink-0 flex-wrap items-center justify-end gap-2 border-t px-4 py-2 sm:pl-6">
      <p className="text-warning-text mr-auto text-[13px] font-medium" role="status">
        {missing > 0 && t("create.missing", { count: missing })}
      </p>
      {step === "place" && (
        <Button type="button" variant="outline" disabled={isPending} onClick={onBack}>
          {t("create.back")}
        </Button>
      )}
      <Button type="submit" disabled={isPending} className="px-[18px] font-semibold">
        {step === "fields" ? t("create.continue") : t(isPending ? "form.saving" : "form.create")}
      </Button>
    </div>
  );
}

/**
 * What the document starts with, beside the form when there is room: the
 * template's PDF, or that there is nothing yet.
 */
function TemplatePreview({
  template,
  templatesHref,
}: {
  template: DocumentTemplateDetail | null;
  templatesHref: string;
}) {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  return (
    <section
      aria-label={t("detail.preview")}
      className="flex min-w-0 flex-1 justify-center px-8 pt-6 max-[1023px]:hidden"
    >
      <div className="bg-card w-full max-w-[640px] overflow-hidden rounded-t-lg border border-b-0 shadow-(--paper-shadow)">
        {template?.pdfUrl ? (
          <iframe
            src={template.pdfUrl}
            title={tTemplates("previewFrameTitle", { name: template.name })}
            className="size-full"
          />
        ) : (
          <p className="text-muted-foreground px-[72px] py-[60px] text-sm">
            {template ? tTemplates("previewNoFiles") : t("create.startsEmpty")}{" "}
            {!template && (
              <Link href={templatesHref} className="text-link hover:underline">
                {t("create.chooseTemplate")}
              </Link>
            )}
          </p>
        )}
      </div>
    </section>
  );
}
