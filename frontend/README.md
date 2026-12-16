# Kova frontend

Next.js (App Router) + Tailwind + shadcn/ui + TanStack Query. See `../SYSTEM.md` §18 and §22.1.

```bash
cp .env.example .env.local   # KOVA_API_URL=http://localhost:8080
pnpm install
pnpm dev                     # http://localhost:3000 (API must be running: see SYSTEM.md §22.1)
pnpm gen:api                 # after an API change: regenerate src/lib/api/schema.d.ts from docs/api/openapi.json
```
