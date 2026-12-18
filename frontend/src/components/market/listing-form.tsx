"use client";

import { Banknote, Boxes, Building2, Save, Tag, Truck } from "lucide-react";
import { useState } from "react";
import { ErrorAlert, Field, SubmitButton, formValues } from "@/components/form";
import { Label } from "@/components/ui/label";
import { Select, Textarea } from "@/components/ui/textarea";
import { describe } from "@/lib/api/client";
import { useCategories } from "@/lib/api/catalog";
import { NIGERIAN_STATES, conditionLabel, type Schemas } from "@/lib/format";

type Request = Schemas["ListingRequest"];

/** Create and edit share this form. Prices are typed in naira and sent in kobo. */
export function ListingForm({
  initial,
  submitLabel,
  onSubmit,
}: {
  initial?: Schemas["ListingDetail"];
  submitLabel: string;
  onSubmit: (body: Request) => Promise<{ error?: unknown }>;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const tree = useCategories();
  const current = initial?.category;
  // The listing's own category stays selectable even if it was since hidden or given subcategories.
  const currentListed = !current || (tree.data ?? []).some((c) =>
    c.subcategories.length ? c.subcategories.some((s) => s.slug === current.slug) : c.slug === current.slug,
  );

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = formValues(e.currentTarget);
    if (!v.category) return setError("Choose a category first.");
    setBusy(true);
    setError(null);
    setSaved(false);
    const { error } = await onSubmit({
      title: v.title,
      description: v.description,
      priceKobo: Math.round(Number(v.price.replace(/,/g, "")) * 100),
      stock: Number(v.stock),
      deliveryDays: Number(v.deliveryDays),
      condition: v.condition as Request["condition"],
      category: v.category,
      city: v.city,
      state: v.state,
    });
    setBusy(false);
    if (error) return setError(describe(error));
    setSaved(true);
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <Field id="title" label="Title" icon={Tag} required minLength={3} maxLength={80} defaultValue={initial?.title} placeholder="Vintage denim jacket, size M" />
      <div className="grid gap-2">
        <Label htmlFor="category" className="text-sm font-semibold">
          Category
        </Label>
        {/* Re-mounts once the tree arrives, so the saved choice is selected. */}
        <Select id="category" name="category" required defaultValue={current?.slug ?? ""} key={tree.data ? "ready" : "loading"} disabled={!tree.data}>
          <option value="" disabled>
            {tree.isError ? "Categories didn't load. Refresh the page" : tree.data ? "Choose the closest match" : "Loading categories…"}
          </option>
          {current && !currentListed ? (
            <option value={current.slug}>{current.parentName ? `${current.parentName} › ${current.name}` : current.name} (current)</option>
          ) : null}
          {(tree.data ?? []).map((c) =>
            c.subcategories.length ? (
              <optgroup key={c.slug} label={c.name}>
                {c.subcategories.map((s) => (
                  <option key={s.slug} value={s.slug}>
                    {s.name}
                  </option>
                ))}
              </optgroup>
            ) : (
              <option key={c.slug} value={c.slug}>
                {c.name}
              </option>
            ),
          )}
        </Select>
      </div>
      <div className="grid gap-2">
        <Label htmlFor="description" className="text-sm font-semibold">
          Description
        </Label>
        <Textarea id="description" name="description" required maxLength={4000} defaultValue={initial?.description} className="min-h-36" placeholder="Size, colour, what's included, any flaws. Honest descriptions mean fewer disputes." />
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="price" label="Price (₦)" icon={Banknote} inputMode="decimal" required pattern="[0-9,]+(\.[0-9]{1,2})?" defaultValue={initial ? String(initial.priceKobo / 100) : undefined} placeholder="25000" />
        <Field id="stock" label="How many do you have?" icon={Boxes} type="number" min={0} max={10000} required defaultValue={initial?.stock ?? 1} />
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="grid gap-2">
          <Label htmlFor="condition" className="text-sm font-semibold">
            Condition
          </Label>
          <Select id="condition" name="condition" defaultValue={initial?.condition ?? "NEW"}>
            {Object.entries(conditionLabel).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </Select>
        </div>
        <Field id="deliveryDays" label="Ships within (days)" icon={Truck} type="number" min={1} max={14} required defaultValue={initial?.deliveryDays ?? 3} hint="After payment. Miss it and the buyer is refunded." />
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="city" label="Ships from (city)" icon={Building2} required maxLength={60} defaultValue={initial?.city} />
        <div className="grid gap-2">
          <Label htmlFor="state" className="text-sm font-semibold">
            State
          </Label>
          <Select id="state" name="state" defaultValue={initial?.state ?? "Lagos"}>
            {NIGERIAN_STATES.map((s) => (
              <option key={s}>{s}</option>
            ))}
          </Select>
        </div>
      </div>
      <ErrorAlert message={error} />
      {saved ? <p className="text-sm font-semibold text-leaf">Saved.</p> : null}
      <SubmitButton busy={busy} icon={Save} className="sm:w-auto sm:justify-self-start">
        {submitLabel}
      </SubmitButton>
    </form>
  );
}
