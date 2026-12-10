"use client";

import { useTranslations } from "next-intl";

import { ToggleGroup, ToggleGroupItem } from "@oba/ui/sky/toggle-group";

import { EDITOR_VIEWS, type EditorView } from "../hooks/use-editor-params";

/** Text, rendered Markdown, or both side by side; only Markdown documents offer it. */
export function ViewToggle({
  view,
  onChange,
}: {
  view: EditorView;
  onChange: (view: EditorView) => void;
}) {
  const t = useTranslations("editor.view");
  return (
    <ToggleGroup
      type="single"
      variant="outline"
      size="sm"
      value={view}
      onValueChange={(value: string) => {
        const next = EDITOR_VIEWS.find((entry: EditorView) => entry === value);
        if (next) onChange(next);
      }}
      aria-label={t("label")}
    >
      {EDITOR_VIEWS.map((entry: EditorView) => (
        <ToggleGroupItem key={entry} value={entry} aria-label={t(entry)}>
          {t(entry)}
        </ToggleGroupItem>
      ))}
    </ToggleGroup>
  );
}
