/** Shield with a star, for the Trusted seller badge (lucide has none). */
export function ShieldStar({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round" aria-hidden>
      <path d="M20 13c0 5-3.5 7.5-8 9-4.500-1.500-8-4-8-9V6l8-4 8 4z" />
      <path d="m12 7.500 1.300 2.700 2.900.4-2.100 2 .5 2.900-2.600-1.400-2.600 1.400.5-2.900-2.100-2 2.900-.4z" fill="currentColor" stroke="none" />
    </svg>
  );
}
