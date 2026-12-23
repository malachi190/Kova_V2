"use client";

import { Building2, Home, Phone, UserRound } from "lucide-react";
import { Field } from "@/components/form";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/textarea";
import { NIGERIAN_STATES, type Schemas } from "@/lib/format";

type Address = Pick<Schemas["SavedAddress"], "name" | "phone" | "address" | "city" | "state">;

/** The inputs of a delivery address, for checkout and the account page. Read them with {@link addressOf}. */
export function AddressFields({ initial }: { initial?: Partial<Address> }) {
  return (
    <>
      <Field id="name" label="Full name" icon={UserRound} autoComplete="name" defaultValue={initial?.name} required maxLength={80} />
      <Field id="phone" label="Phone number" icon={Phone} type="tel" autoComplete="tel" placeholder="0801 234 5678" defaultValue={initial?.phone} required />
      <Field id="address" label="Street address" icon={Home} autoComplete="street-address" defaultValue={initial?.address} required maxLength={200} />
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="city" label="City or town" icon={Building2} autoComplete="address-level2" defaultValue={initial?.city} required maxLength={60} />
        <div className="grid gap-2">
          <Label htmlFor="state" className="text-sm font-semibold">
            State
          </Label>
          <Select id="state" name="state" defaultValue={initial?.state ?? "Lagos"} required>
            {NIGERIAN_STATES.map((s) => (
              <option key={s}>{s}</option>
            ))}
          </Select>
        </div>
      </div>
    </>
  );
}

export function addressOf(v: Record<string, string>): Address {
  return { name: v.name, phone: v.phone, address: v.address, city: v.city, state: v.state };
}
