"use client";

import { useQueryClient } from "@tanstack/react-query";
import { ArrowRight, LogOut, PencilLine, Phone, Store } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ErrorAlert, Field, PasswordField, SubmitButton, formValues } from "@/components/form";
import { PageLoading, RequireAuth } from "@/components/require-auth";
import { Button } from "@/components/ui/button";
import { api, describe, sessionCall } from "@/lib/api/client";
import { keys, useMe } from "@/lib/api/queries";
import { useAuth } from "@/lib/auth/auth-provider";
import { Addresses } from "./addresses";

const roleNames: Record<string, string> = { BUYER: "Buyer", VENDOR: "Seller", ADMIN: "Admin" };

export default function AccountPage() {
  return (
    <RequireAuth>
      <Account />
    </RequireAuth>
  );
}

function Account() {
  const { data: me, isLoading } = useMe();
  if (isLoading || !me) return <PageLoading />;
  const isVendor = me.roles.includes("VENDOR");
  const name = me.displayName ?? me.email;

  return (
    <div className="mx-auto grid max-w-2xl animate-rise gap-6 px-4 py-10 sm:px-6">
      <section className="flex flex-wrap items-center gap-5 rounded-3xl bg-card p-6 ring-1 ring-black/5">
        <span className="grid size-16 shrink-0 place-items-center rounded-2xl bg-mint font-display text-2xl font-bold text-forest uppercase">
          {name.charAt(0)}
        </span>
        <div className="grid min-w-0 flex-1 gap-1">
          <DisplayName name={name} />
          <p className="truncate text-muted-foreground">{me.email}</p>
          {me.phone ? <p className="text-sm text-muted-foreground">{me.phone}</p> : null}
        </div>
        <ul className="flex w-full flex-wrap gap-2">
          {me.roles.map((role) => (
            <li key={role} className="rounded-full bg-mint px-3 py-1 text-sm font-semibold text-forest">
              {roleNames[role] ?? role}
            </li>
          ))}
        </ul>
      </section>

      {isVendor ? (
        <Link
          href="/seller"
          className="group flex items-center gap-4 rounded-3xl bg-forest p-6 text-white transition-transform hover:-translate-y-0.5"
        >
          <span className="grid size-12 place-items-center rounded-2xl bg-sun text-forest">
            <Store className="size-6" />
          </span>
          <span className="flex-1">
            <span className="block font-display text-lg font-bold">Seller dashboard</span>
            <span className="text-white/75">Listings, orders, wallet and payouts</span>
          </span>
          <ArrowRight className="size-5 transition-transform group-hover:translate-x-1" />
        </Link>
      ) : me.roles.includes("ADMIN") ? null : (
        <BecomeSeller />
      )}

      {me.roles.includes("ADMIN") ? null : <Addresses />}
      <SignOut />
    </div>
  );
}

/** Phones have no room for this in the header, so it lives here too. */
function SignOut() {
  const { signOut } = useAuth();
  const router = useRouter();
  return (
    <Button
      variant="outline"
      className="justify-self-center"
      onClick={async () => {
        await signOut();
        router.push("/");
      }}
    >
      <LogOut data-icon="inline-start" /> Sign out
    </Button>
  );
}

function DisplayName({ name }: { name: string }) {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!editing) {
    return (
      <div className="flex min-w-0 items-center gap-1">
        <h1 className="truncate text-2xl font-bold">{name}</h1>
        <Button variant="ghost" size="icon-sm" aria-label="Change your name" onClick={() => setEditing(true)}>
          <PencilLine />
        </Button>
      </div>
    );
  }
  return (
    <form
      className="grid gap-2"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        const { data, error } = await api.PATCH("/api/v1/me", { body: { displayName: formValues(e.currentTarget).displayName } });
        setBusy(false);
        if (!data) return setError(describe(error));
        queryClient.setQueryData(keys.me, data);
        setEditing(false);
      }}
    >
      <Field id="displayName" label="Your name" defaultValue={name} autoComplete="name" required maxLength={60} autoFocus />
      <ErrorAlert message={error} />
      <SubmitButton busy={busy} className="w-auto justify-self-start">
        Save
      </SubmitButton>
    </form>
  );
}

function BecomeSeller() {
  const { signIn } = useAuth();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const v = formValues(e.currentTarget);
    const result = await sessionCall("become-seller", { password: v.password, phone: v.phone }, true);
    setBusy(false);
    if (!result.ok) return setError(describe(result.problem));
    signIn(result.session); // the new token carries the VENDOR role
    await queryClient.invalidateQueries({ queryKey: keys.me });
  }

  return (
    <section className="grid gap-5 rounded-3xl bg-sun p-6 text-forest">
      <div className="grid gap-2">
        <h2 className="text-2xl font-bold">Got something to sell?</h2>
        <p className="text-forest/80">
          Open a store on the same account. Sellers sign in with a password, because they get paid through Kova.
        </p>
      </div>
      {open ? (
        <form onSubmit={submit} className="grid animate-rise gap-4 rounded-2xl bg-card p-5 text-foreground">
          <Field id="phone" label="Phone number" type="tel" autoComplete="tel" placeholder="0803 123 4567" icon={Phone} required />
          <PasswordField id="password" label="Choose a password" autoComplete="new-password" minLength={10} required hint="At least 10 characters." />
          <ErrorAlert message={error} />
          <SubmitButton busy={busy} icon={ArrowRight} iconEnd>
            Become a seller
          </SubmitButton>
        </form>
      ) : (
        <Button className="justify-self-start bg-forest hover:bg-forest-soft" onClick={() => setOpen(true)}>
          <Store data-icon="inline-start" />
          Start selling
        </Button>
      )}
    </section>
  );
}

