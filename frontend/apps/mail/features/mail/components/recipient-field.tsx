"use client";

import { useRef, useState, type ComponentProps, type ReactNode, type Ref } from "react";
import { X } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { cn } from "@/lib/utils";
import { addAddresses } from "../lib/recipients";
import { isFullAddress, LONGEST } from "../schemas";

export type RecipientFieldProps = {
  name: "to" | "cc";
  value: string[];
  onChange: (addresses: string[]) => void;
  onBlur: () => void;
  /** What is typed and not an address of the list yet; the form adds it before it sends or saves. */
  text: string;
  onTextChange: (text: string) => void;
  ref?: Ref<HTMLInputElement>;
  placeholder?: string;
  /** Stands at the end of the row, after the field. */
  end?: ReactNode;
} & Pick<ComponentProps<"input">, "id" | "disabled" | "aria-describedby" | "aria-invalid">;

/** A typed address is whole once a comma, a semicolon or a space follows it. */
const ENDS_ADDRESS = /[,;]|@\S*\s/;

/** Pasted text with one of these in it is a list of addresses. */
const IS_LIST = /[,;\s]/;

/**
 * The addresses of one row as chips, with a field to type the next one. Each
 * chip says in words when its address is not valid, and has a remove button
 * named after the address. Backspace in the empty field first selects the last
 * chip, so one press too many does not take an address away unseen.
 */
export function RecipientField({
  name,
  value,
  onChange,
  onBlur,
  text,
  onTextChange,
  ref,
  placeholder,
  end,
  ...inputProps
}: RecipientFieldProps) {
  const t = useTranslations("mail.compose");
  const input = useRef<HTMLInputElement | null>(null);
  const [isLastSelected, setLastSelected] = useState(false);
  const add = (typed: string) => {
    if (typed.trim()) onChange(addAddresses(value, typed));
    onTextChange("");
  };
  const remove = (address: string) => {
    onChange(value.filter((known) => known !== address));
    setLastSelected(false);
    input.current?.focus();
  };
  const setRef = (node: HTMLInputElement | null) => {
    input.current = node;
    if (typeof ref === "function") ref(node);
    else if (ref) ref.current = node;
  };

  return (
    <div className="flex min-h-12 flex-1 flex-wrap items-center gap-1.5 py-1.5">
      {value.map((address, index) => {
        const isValid = isFullAddress(address);
        const isSelected = isLastSelected && index === value.length - 1;
        return (
          <span
            key={address}
            className={cn(
              "bg-secondary inline-flex max-w-full items-center gap-1 rounded-[10px] border border-transparent py-0.5 pr-0.5 pl-2.5 text-[13.5px]",
              !isValid && "border-error border-dashed",
              isSelected && "ring-ring ring-2"
            )}
          >
            <span className="break-all">{address}</span>
            {!isValid && <span className="text-error shrink-0">{t("notValid")}</span>}
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              aria-label={t("removeRecipient", { address })}
              onClick={() => remove(address)}
            >
              <X aria-hidden className="text-muted-foreground" />
            </Button>
          </span>
        );
      })}
      <input
        {...inputProps}
        ref={setRef}
        name={name}
        // An email field drops the space that ends an address, so this one takes text.
        type="text"
        inputMode="email"
        autoComplete="off"
        spellCheck={false}
        value={text}
        maxLength={LONGEST.to}
        placeholder={value.length === 0 ? placeholder : undefined}
        onChange={(event) => {
          setLastSelected(false);
          const typed = event.target.value;
          if (ENDS_ADDRESS.test(typed)) add(typed);
          else onTextChange(typed);
        }}
        onPaste={(event) => {
          // The pasted text takes the place of the selection, as it would in any field.
          const { selectionStart, selectionEnd } = event.currentTarget;
          const start = selectionStart ?? text.length;
          const pasted = event.clipboardData.getData("text/plain");
          const next = text.slice(0, start) + pasted + text.slice(selectionEnd ?? start);
          // Only a list or a whole address is ready for chips; the rest of an address is still typed.
          if (!IS_LIST.test(next.trim()) && !isFullAddress(next.trim())) return;
          event.preventDefault();
          setLastSelected(false);
          add(next);
        }}
        onKeyDown={(event) => {
          if (event.key === "Enter" && text.trim()) {
            event.preventDefault();
            add(text);
          } else if (event.key === "Backspace" && text === "" && value.length > 0) {
            event.preventDefault();
            const last = value[value.length - 1];
            if (isLastSelected && last) remove(last);
            else setLastSelected(true);
          } else setLastSelected(false);
        }}
        onBlur={() => {
          setLastSelected(false);
          add(text);
          onBlur();
        }}
        className="placeholder:text-muted-foreground h-9 min-w-32 flex-1 bg-transparent text-base outline-none md:text-sm"
      />
      {end}
    </div>
  );
}
