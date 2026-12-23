import { Pill } from "@/components/market/bits";
import { contactKind } from "@/components/market/chat-warning";
import { when, type Schemas } from "@/lib/format";

/** Messages as an admin reads them: who, when, what the check found. */
export function AdminMessages({ chat: c }: { chat: Schemas["AdminChat"] }) {
  return (
    <ul className="grid gap-3">
      {c.messages.map((m) => (
        <li key={m.id} className="grid gap-1.5 rounded-2xl bg-muted px-4 py-3">
          <span className="flex flex-wrap items-baseline gap-2 text-sm">
            <span className="font-bold">{m.fromSeller ? c.storeName : c.buyerName}</span>
            <span className="text-muted-foreground">
              {m.fromSeller ? "seller" : "buyer"} · {when(m.sentAt)}
            </span>
            {m.flags.map((f) => (
              <Pill key={f} tone="danger">
                {contactKind[f]}
              </Pill>
            ))}
          </span>
          <p className="break-words whitespace-pre-line">{m.text}</p>
        </li>
      ))}
    </ul>
  );
}
