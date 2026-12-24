"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { Send } from "lucide-react";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { Button } from "@oba/ui/sky/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { useRelations } from "@/features/relations/hooks/use-relations";
import { relationErrorText } from "@/features/relations/lib/relation-error";
import { RELATION_TYPES } from "@/features/relations/lib/relation-filters";
import { RelationType, RelationTypeSchema } from "@/features/relations/schemas";
import { relationPickerQuery } from "../lib/reach-out";
import { ReachOutDialog } from "./reach-out-dialog";

/** The relation the user chose, kept with its name for the reach-out dialog's title. */
interface PickedRelation {
  id: string;
  name: string;
}

/**
 * Reach out from the Outreaches page: the user first picks the relation type
 * and then a relation of that type, searched by name on the server, and then
 * prepares the outreach in the same dialog a relation's own page opens. "Go
 * to Contacts" there leads to the relation's page, since this page has no
 * Contacts card.
 */
export function ReachOutButton() {
  const t = useTranslations("outreaches.reachOut");
  const [pickerOpen, setPickerOpen] = useState(false);
  const [relation, setRelation] = useState<PickedRelation | null>(null);
  const [reachOutOpen, setReachOutOpen] = useState(false);

  return (
    <>
      <Button onClick={() => setPickerOpen(true)}>
        <Send aria-hidden="true" />
        {t("button")}
      </Button>
      <Dialog open={pickerOpen} onOpenChange={setPickerOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>{t("relationTitle")}</DialogTitle>
            <DialogDescription>{t("relationDescription")}</DialogDescription>
          </DialogHeader>
          {/* Mounted per open, so a reopened picker starts empty with a fresh search. */}
          {pickerOpen && (
            <RelationPicker
              onCancel={() => setPickerOpen(false)}
              onPick={(picked) => {
                setRelation(picked);
                setPickerOpen(false);
                setReachOutOpen(true);
              }}
            />
          )}
        </DialogContent>
      </Dialog>
      {relation && (
        <ReachOutDialog
          relationId={relation.id}
          relationName={relation.name}
          open={reachOutOpen}
          onOpenChange={setReachOutOpen}
          contactsHref={`/relations/${relation.id}#contacts`}
        />
      )}
    </>
  );
}

/**
 * The type first, Lead preselected as most reach-outs go to leads, then a
 * relation of that type. Another type drops the picked relation, which is
 * not of that type.
 */
function RelationPicker({
  onCancel,
  onPick,
}: {
  onCancel: () => void;
  onPick: (relation: PickedRelation) => void;
}) {
  const t = useTranslations("outreaches.reachOut");
  const tRelations = useTranslations("relations");
  const [type, setType] = useState<RelationType>(RelationType.LEAD);
  const [search, setSearch] = useState("");
  const [picked, setPicked] = useState<PickedRelation | null>(null);
  const query = useMemo(() => relationPickerQuery(type, search), [type, search]);
  const relations = useRelations(query);

  const typeOptions = useMemo(
    (): SelectOption[] =>
      RELATION_TYPES.map((option) => ({ value: option, label: tRelations(`types.${option}`) })),
    [tRelations]
  );

  const options = useMemo((): SelectOption[] => {
    const found = (relations.data?.data ?? []).map((relation) => ({
      value: relation.id,
      label: relation.name,
    }));
    // The select shows only the label of an option, so the picked relation
    // stays among the options when a later search no longer finds it.
    if (picked && !found.some((option) => option.value === picked.id)) {
      found.unshift({ value: picked.id, label: picked.name });
    }
    return found;
  }, [relations.data?.data, picked]);

  return (
    <>
      <SelectFieldStandalone
        label={t("typeLabel")}
        value={type}
        onValueChange={(value) => {
          const parsed = RelationTypeSchema.safeParse(value);
          if (parsed.success && parsed.data !== type) {
            setType(parsed.data);
            setPicked(null);
          }
        }}
        options={typeOptions}
        required
      />
      <div className="flex flex-col gap-1">
        <SelectFieldStandalone
          label={t("relationLabel")}
          placeholder={t("relationPlaceholder")}
          searchPlaceholder={t("relationSearchPlaceholder")}
          value={picked?.id ?? ""}
          onValueChange={(value) => {
            const option = options.find((candidate) => candidate.value === value);
            setPicked(option ? { id: option.value, name: option.label } : null);
          }}
          options={options}
          onSearchChange={setSearch}
          // The rows of the previous type or search stay until the new ones
          // arrive; they do not match the choice, so they cannot be picked.
          isLoading={
            relations.isPlaceholderData || (relations.data === undefined && relations.isFetching)
          }
          required
        />
        {relations.isError && (
          <p className="text-destructive text-sm" role="alert">
            {relationErrorText(relations.error, tRelations, "errors.loadHint")}
          </p>
        )}
      </div>
      <DialogFooter>
        <Button variant="outline" onClick={onCancel}>
          {t("cancel")}
        </Button>
        <Button disabled={picked === null} onClick={() => picked && onPick(picked)}>
          {t("next")}
        </Button>
      </DialogFooter>
    </>
  );
}
