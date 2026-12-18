"use client";

import { useQueryClient } from "@tanstack/react-query";
import { ArrowDown, ArrowUp, ChevronDown, EyeOff, FolderTree, Pencil, Plus, Save, Trash2, X } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { AdminOnly } from "@/components/gates";
import { Empty, PageTitle, Pill } from "@/components/market/bits";
import { PageLoading } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useAdminCategories } from "@/lib/api/admin";
import { api, describe } from "@/lib/api/client";
import { CategoryIcon } from "@/components/market/category-icon";
import type { Schemas } from "@/lib/format";

type Node = Schemas["AdminCategoryView"];

/** Runs one admin change, shows its error, and refreshes both the admin and the public tree. */
function useChange() {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function run(call: Promise<{ error?: unknown }>, after?: () => void) {
    setBusy(true);
    setError(null);
    const { error } = await call;
    setBusy(false);
    if (error) return setError(describe(error));
    after?.();
    void queryClient.invalidateQueries({ queryKey: ["admin", "categories"] });
    void queryClient.invalidateQueries({ queryKey: ["categories"] });
  }
  return { busy, error, run };
}

function CategoriesContent() {
  const tree = useAdminCategories();
  const [open, setOpen] = useState<string | null>(null);
  if (tree.isPending) return <PageLoading />;
  if (tree.isError) return <p className="text-destructive">{describe(tree.error)}</p>;
  const { categories, icons } = tree.data;

  return (
    <div className="grid animate-rise gap-6">
      <PageTitle title="Categories">
        Two levels: a category and its subcategories. Sellers pick the closest subcategory. Renaming keeps every link
        working; hiding takes a category off menus and the sellers&apos; list while its listings stay up.
      </PageTitle>
      <AddForm icons={icons} />
      {categories.length === 0 ? (
        <Empty icon={FolderTree} title="No categories">
          Add the first one above.
        </Empty>
      ) : (
        <ul className="grid gap-3">
          {categories.map((c, i) => (
            <li key={c.id} className="rounded-3xl bg-card ring-1 ring-black/5">
              <Row node={c} icons={icons} first={i === 0} last={i === categories.length - 1}
                   open={open === c.id} onToggle={() => setOpen(open === c.id ? null : c.id)} />
              {open === c.id ? (
                <div className="grid gap-2 border-t px-4 pt-3 pb-4 sm:pl-16">
                  {c.subcategories.length === 0 ? (
                    <p className="text-sm text-muted-foreground">
                      {c.slug === "other" ? "Other is the catch-all and has no subcategories." : "No subcategories yet: sellers pick this category itself."}
                    </p>
                  ) : (
                    <ul className="grid gap-1">
                      {c.subcategories.map((s, j) => (
                        <li key={s.id}>
                          <Row node={s} icons={icons} first={j === 0} last={j === c.subcategories.length - 1} />
                        </li>
                      ))}
                    </ul>
                  )}
                  {c.slug === "other" ? null : <AddForm parent={c} icons={icons} />}
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function Row({ node, icons, first, last, open, onToggle }: {
  node: Node; icons: string[]; first: boolean; last: boolean; open?: boolean; onToggle?: () => void;
}) {
  const top = onToggle !== undefined;
  const [editing, setEditing] = useState(false);
  const change = useChange();
  const path = { params: { path: { id: node.id } } };
  const move = (direction: "up" | "down") =>
    change.run(api.POST("/api/v1/admin/categories/{id}/move", { params: { path: { id: node.id }, query: { direction } } }));

  if (editing) {
    return (
      <EditForm node={node} icons={top ? icons : null} onDone={() => setEditing(false)} />
    );
  }
  return (
    <div className={cn("grid gap-1", top ? "p-4" : "py-1")}>
      <div className="flex flex-wrap items-center gap-3">
        {top ? (
          <span className={cn("grid size-10 place-items-center rounded-xl", node.hidden ? "bg-muted text-muted-foreground" : "bg-mint text-forest")}>
            <CategoryIcon icon={node.icon} className="size-5" />
          </span>
        ) : null}
        <button type="button" onClick={onToggle} disabled={!top} className="grid min-w-0 flex-1 text-left disabled:cursor-default">
          <span className={cn("flex items-center gap-2 font-semibold", node.hidden && "text-muted-foreground")}>
            {node.name}
            {node.hidden ? <Pill tone="muted"><EyeOff className="size-3" aria-hidden /> Hidden</Pill> : null}
            {top ? <ChevronDown className={cn("size-4 text-muted-foreground transition-transform", open && "rotate-180")} aria-hidden /> : null}
          </span>
          <span className="text-xs text-muted-foreground">
            /{node.slug} · {node.listings.toLocaleString()} {node.listings === 1 ? "listing" : "listings"}
            {top ? ` · ${node.subcategories.length} subcategories` : ""}
          </span>
        </button>
        <div className="flex items-center gap-0.5">
          <Button variant="ghost" size="icon" aria-label={`Move ${node.name} up`} disabled={first || change.busy} onClick={() => move("up")}>
            <ArrowUp />
          </Button>
          <Button variant="ghost" size="icon" aria-label={`Move ${node.name} down`} disabled={last || change.busy} onClick={() => move("down")}>
            <ArrowDown />
          </Button>
          <Button variant="ghost" size="icon" aria-label={`Edit ${node.name}`} onClick={() => setEditing(true)}>
            <Pencil />
          </Button>
          {node.slug === "other" ? null : (
            <Button
              variant="ghost"
              size="icon"
              aria-label={`Delete ${node.name}`}
              disabled={change.busy}
              onClick={() => {
                if (window.confirm(`Delete "${node.name}"? This can't be undone.`)) void change.run(api.DELETE("/api/v1/admin/categories/{id}", path));
              }}
            >
              <Trash2 />
            </Button>
          )}
        </div>
      </div>
      {change.error ? <p role="alert" className="text-sm text-destructive">{change.error}</p> : null}
    </div>
  );
}

function EditForm({ node, icons, onDone }: { node: Node; icons: string[] | null; onDone: () => void }) {
  const change = useChange();
  const [name, setName] = useState(node.name);
  const [icon, setIcon] = useState(node.icon ?? "shapes");
  const [hidden, setHidden] = useState(node.hidden);
  return (
    <form
      className="grid gap-3 p-4"
      onSubmit={(e) => {
        e.preventDefault();
        void change.run(
          api.PUT("/api/v1/admin/categories/{id}", { params: { path: { id: node.id } }, body: { name, icon: icons ? icon : undefined, hidden } }),
          onDone,
        );
      }}
    >
      <Input value={name} onChange={(e) => setName(e.target.value)} required minLength={2} maxLength={40} aria-label="Name" />
      {icons ? <IconPicker icons={icons} value={icon} onChange={setIcon} /> : null}
      {node.slug === "other" ? null : (
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={hidden} onChange={(e) => setHidden(e.target.checked)} className="size-4 accent-forest" />
          Hidden: off menus and the sellers&apos; list; its {node.listings.toLocaleString()} listings stay up
        </label>
      )}
      {change.error ? <p role="alert" className="text-sm text-destructive">{change.error}</p> : null}
      <div className="flex gap-2">
        <Button type="submit" disabled={change.busy}>
          <Save data-icon="inline-start" /> Save
        </Button>
        <Button type="button" variant="ghost" onClick={onDone}>
          <X data-icon="inline-start" /> Cancel
        </Button>
      </div>
    </form>
  );
}

function AddForm({ parent, icons }: { parent?: Node; icons: string[] }) {
  const change = useChange();
  const [name, setName] = useState("");
  const [icon, setIcon] = useState("shapes");
  const [picking, setPicking] = useState(false);
  return (
    <form
      className={cn("grid gap-3", !parent && "rounded-3xl bg-card p-4 ring-1 ring-black/5")}
      onSubmit={(e) => {
        e.preventDefault();
        void change.run(
          api.POST("/api/v1/admin/categories", { body: parent ? { parent: parent.slug, name } : { name, icon } }),
          () => setName(""),
        );
      }}
    >
      <div className="flex flex-wrap gap-2">
        {!parent ? (
          <Button type="button" variant="outline" size="icon" aria-label="Choose an icon" onClick={() => setPicking(!picking)}>
            <CategoryIcon icon={icon} />
          </Button>
        ) : null}
        <Input
          value={name}
          onChange={(e) => setName(e.target.value)}
          required
          minLength={2}
          maxLength={40}
          placeholder={parent ? `New subcategory in ${parent.name}` : "New category"}
          aria-label={parent ? `New subcategory in ${parent.name}` : "New category"}
          className="min-w-48 flex-1"
        />
        <Button type="submit" variant={parent ? "outline" : "default"} disabled={change.busy}>
          <Plus data-icon="inline-start" /> {parent ? "Add subcategory" : "Add category"}
        </Button>
      </div>
      {!parent && picking ? <IconPicker icons={icons} value={icon} onChange={(v) => { setIcon(v); setPicking(false); }} /> : null}
      {change.error ? <p role="alert" className="text-sm text-destructive">{change.error}</p> : null}
    </form>
  );
}

function IconPicker({ icons, value, onChange }: { icons: string[]; value: string; onChange: (icon: string) => void }) {
  return (
    <div role="radiogroup" aria-label="Icon" className="flex flex-wrap gap-1.5">
      {icons.map((key) => (
          <button
            key={key}
            type="button"
            role="radio"
            aria-checked={value === key}
            aria-label={key}
            onClick={() => onChange(key)}
            className={cn("grid size-10 place-items-center rounded-xl ring-1 ring-black/5", value === key ? "bg-forest text-white" : "bg-card hover:bg-mint")}
          >
            <CategoryIcon icon={key} className="size-5" />
          </button>
      ))}
    </div>
  );
}

export default function AdminCategories() {
  return (
    <AdminOnly>
      <CategoriesContent />
    </AdminOnly>
  );
}
