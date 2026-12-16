"use client";

import { AlertCircle, Eye, EyeOff, Loader2, LockKeyhole, type LucideIcon } from "lucide-react";
import { useState, type ComponentProps, type ReactNode } from "react";
import { cn } from "cn";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

/** Icon drawn inside the start of an input. */
function InputIcon({ icon: Icon }: { icon?: LucideIcon }) {
  if (!Icon) return null;
  return <Icon aria-hidden className="pointer-events-none absolute top-1/2 left-4 size-[18px] -translate-y-1/2 text-muted-foreground" />;
}

export function Field({
  label,
  id,
  hint,
  icon,
  className,
  ...input
}: { label: string; id: string; hint?: ReactNode; icon?: LucideIcon } & ComponentProps<"input">) {
  return (
    <div className="grid gap-2">
      <Label htmlFor={id} className="text-sm font-semibold">
        {label}
      </Label>
      <div className="relative">
        <InputIcon icon={icon} />
        <Input id={id} name={id} className={cn(icon && "pl-11", className)} {...input} />
      </div>
      {hint ? <p className="text-[13px] text-muted-foreground">{hint}</p> : null}
    </div>
  );
}

/** Password with a show/hide toggle. */
export function PasswordField({ label, id, hint, ...input }: { label: string; id: string; hint?: ReactNode } & ComponentProps<"input">) {
  const [shown, setShown] = useState(false);
  return (
    <div className="grid gap-2">
      <Label htmlFor={id} className="text-sm font-semibold">
        {label}
      </Label>
      <div className="relative">
        <InputIcon icon={LockKeyhole} />
        <Input id={id} name={id} type={shown ? "text" : "password"} className="pr-12 pl-11" {...input} />
        <button
          type="button"
          onClick={() => setShown((s) => !s)}
          className="absolute inset-y-0 right-0 grid w-12 place-items-center rounded-r-xl text-muted-foreground hover:text-foreground focus-visible:outline-2 focus-visible:outline-primary"
          aria-label={shown ? "Hide password" : "Show password"}
        >
          {shown ? <EyeOff className="size-5" /> : <Eye className="size-5" />}
        </button>
      </div>
      {hint ? <p className="text-[13px] text-muted-foreground">{hint}</p> : null}
    </div>
  );
}

/** One real input (so paste and SMS/email autofill work) drawn as six boxes. */
export function CodeInput({ id = "code", label = "Code", length = 6, autoFocus = true }: { id?: string; label?: string; length?: number; autoFocus?: boolean }) {
  const [value, setValue] = useState("");
  const [focused, setFocused] = useState(false);
  const active = Math.min(value.length, length - 1);
  return (
    <div className="grid gap-2">
      <Label htmlFor={id} className="text-sm font-semibold">
        {label}
      </Label>
      <div className="relative">
        <input
          id={id}
          name={id}
          value={value}
          onChange={(e) => setValue(e.target.value.replace(/\D/g, "").slice(0, length))}
          onFocus={() => setFocused(true)}
          onBlur={() => setFocused(false)}
          inputMode="numeric"
          autoComplete="one-time-code"
          pattern={`\\d{${length}}`}
          maxLength={length}
          required
          autoFocus={autoFocus}
          className="absolute inset-0 z-10 w-full cursor-text text-base caret-transparent opacity-0"
        />
        <div aria-hidden className="grid grid-cols-6 gap-2">
          {Array.from({ length }, (_, i) => (
            <div
              key={`${i}-${value[i] ?? ""}`}
              className={cn(
                "grid h-14 place-items-center rounded-xl border-2 border-input bg-card font-display text-xl font-bold transition-colors",
                value[i] && "animate-pop border-forest/40",
                focused && i === active && "border-primary ring-4 ring-primary/15",
              )}
            >
              {value[i] ?? ""}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

export function ErrorAlert({ message }: { message: string | null }) {
  if (!message) return null;
  return (
    <p role="alert" className="flex animate-rise gap-2 rounded-xl bg-destructive/8 px-4 py-3 text-sm text-destructive">
      <AlertCircle className="mt-0.5 size-4 shrink-0" />
      <span>{message}</span>
    </p>
  );
}

/** Full-width submit with an optional icon (start, or end for "next" arrows) and a spinner while busy. */
export function SubmitButton({
  busy,
  children,
  className,
  icon: Icon,
  iconEnd = false,
  ...props
}: { busy: boolean; icon?: LucideIcon; iconEnd?: boolean } & ComponentProps<typeof Button>) {
  return (
    <Button type="submit" disabled={busy} className={cn("w-full", className)} {...props}>
      {busy ? (
        <Loader2 className="size-5 animate-spin" aria-label="Working" />
      ) : (
        <>
          {Icon && !iconEnd ? <Icon data-icon="inline-start" className="size-[18px]" /> : null}
          {children}
          {Icon && iconEnd ? <Icon data-icon="inline-end" className="size-[18px]" /> : null}
        </>
      )}
    </Button>
  );
}

/** Title + one line under it, for forms. */
export function FormHeading({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="grid gap-2">
      <h1 className="text-[28px] font-bold sm:text-[32px]">{title}</h1>
      {children ? <p className="text-muted-foreground">{children}</p> : null}
    </div>
  );
}

/** Reads a form's fields as strings. */
export function formValues(form: HTMLFormElement): Record<string, string> {
  return Object.fromEntries([...new FormData(form).entries()].map(([k, v]) => [k, String(v).trim()]));
}
