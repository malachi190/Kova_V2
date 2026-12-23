"use client";

import { useQueryClient } from "@tanstack/react-query";
import { MessageSquareReply, PencilLine, Star } from "lucide-react";
import { useState } from "react";
import { cn } from "cn";
import { ErrorAlert } from "@/components/form";
import { Card } from "@/components/market/bits";
import { ReportPerson } from "@/components/market/report-person";
import { Stars } from "@/components/market/stars";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { api, describe } from "@/lib/api/client";
import { useOrderReview, useStoreReviews } from "@/lib/api/reviews";
import { day, type Schemas } from "@/lib/format";

type Review = Schemas["ReviewView"];

const words = ["", "Bad", "Not great", "Okay", "Good", "Excellent"];

/** One review as everyone sees it. */
export function ReviewItem({ review: r, store }: { review: Review; store: string }) {
  return (
    <article className="grid gap-2">
      <header className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <Stars value={r.rating} />
        <span className="font-semibold">{r.reviewerName}</span>
        <span className="text-sm text-muted-foreground">{day(r.createdAt)}</span>
      </header>
      {r.comment ? <p className="break-words whitespace-pre-line">{r.comment}</p> : null}
      <p className="text-sm text-muted-foreground">Bought: {r.itemTitle}</p>
      {r.reply ? (
        <div className="rounded-2xl bg-mint/50 px-4 py-3">
          <p className="text-sm font-bold">{store} replied</p>
          <p className="break-words whitespace-pre-line">{r.reply}</p>
        </div>
      ) : null}
    </article>
  );
}

/** Reviews on a store page: the spread of stars, then the reviews, newest first. */
export function StoreReviews({ storeId, storeName, trust, first }: { storeId: string; storeName: string; trust: Schemas["StoreTrust"]; first: Schemas["ReviewPage"] }) {
  const list = useStoreReviews(storeId, first);
  if (!trust.reviews || trust.rating == null) return null;
  const reviews = list.data?.pages.flatMap((p) => p.items) ?? [];
  return (
    <section id="reviews" className="grid scroll-mt-24 gap-5">
      <h2 className="text-[24px] font-bold">Reviews</h2>
      <div className="grid items-start gap-6 lg:grid-cols-[280px_minmax(0,1fr)]">
        <Card className="grid gap-4">
          <div className="flex items-center gap-3">
            <span className="font-display text-4xl font-bold">{trust.rating.toFixed(1)}</span>
            <span className="grid gap-0.5">
              <Stars value={trust.rating} />
              <span className="text-sm text-muted-foreground">
                {trust.reviews.toLocaleString()} {trust.reviews === 1 ? "review" : "reviews"}
              </span>
            </span>
          </div>
          <ul className="grid gap-1.5">
            {[5, 4, 3, 2, 1].map((n) => {
              const count = trust.stars[n - 1] ?? 0;
              return (
                <li key={n} className="flex items-center gap-2 text-sm" aria-label={`${n} stars: ${count}`}>
                  <span className="w-3 text-right tabular-nums">{n}</span>
                  <span className="h-2 flex-1 overflow-hidden rounded-full bg-muted">
                    <span className="block h-full rounded-full bg-sun" style={{ width: `${(100 * count) / trust.reviews}%` }} />
                  </span>
                  <span className="w-7 text-right text-muted-foreground tabular-nums">{count}</span>
                </li>
              );
            })}
          </ul>
          <p className="text-xs text-muted-foreground">Only people who bought from this store on Kova can review it.</p>
        </Card>
        <div className="grid gap-5">
          <ul className="grid divide-y divide-border">
            {reviews.map((r) => (
              <li key={r.id} className="py-5 first:pt-0">
                <ReviewItem review={r} store={storeName} />
              </li>
            ))}
          </ul>
          {list.isError ? <ErrorAlert message={describe(list.error)} /> : null}
          {list.hasNextPage ? (
            <Button variant="outline" className="justify-self-start" disabled={list.isFetchingNextPage} onClick={() => list.fetchNextPage()}>
              {list.isFetchingNextPage ? "Loading…" : "Show more reviews"}
            </Button>
          ) : null}
        </div>
      </div>
    </section>
  );
}

/** On a completed order: the buyer writes or changes the review, the seller reads it and replies. */
export function OrderReview({ orderId, side, storeName }: { orderId: string; side: "buyer" | "seller"; storeName: string }) {
  const q = useOrderReview(orderId, true);
  const [editing, setEditing] = useState(false);
  if (!q.data) return null;
  const { review, canWrite } = q.data;

  if (side === "buyer") {
    if (canWrite && (!review || editing)) {
      return <ReviewForm orderId={orderId} storeName={storeName} review={review ?? undefined} onDone={() => setEditing(false)} onCancel={review ? () => setEditing(false) : undefined} />;
    }
    if (!review) return null;
    return (
      <Card className="grid gap-4">
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-lg font-bold">Your review</h2>
          {canWrite ? (
            <Button variant="ghost" size="sm" onClick={() => setEditing(true)}>
              <PencilLine data-icon="inline-start" /> Change
            </Button>
          ) : null}
        </div>
        {review.hidden ? <p className="rounded-2xl bg-muted px-4 py-3 text-sm">Kova took this review down because it broke our rules.</p> : null}
        <ReviewItem review={review} store={storeName} />
      </Card>
    );
  }
  if (!review || review.hidden) return null;
  return (
    <Card className="grid gap-4">
      <h2 className="text-lg font-bold">The buyer&apos;s review</h2>
      <ReviewItem review={review} store={storeName} />
      {review.reply ? null : <ReplyForm reviewId={review.id} orderId={orderId} />}
      <ReportPerson context="REVIEW" contextId={review.id} label="Report this review" title="What's wrong with this review?" />
    </Card>
  );
}

function ReviewForm({ orderId, storeName, review, onDone, onCancel }: { orderId: string; storeName: string; review?: Review; onDone: () => void; onCancel?: () => void }) {
  const queryClient = useQueryClient();
  const [rating, setRating] = useState(review?.rating ?? 0);
  const [hover, setHover] = useState(0);
  const [comment, setComment] = useState(review?.comment ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const shown = hover || rating;
  return (
    <Card>
      <form
        className="grid gap-4"
        onSubmit={async (e) => {
          e.preventDefault();
          if (!rating) return setError("Tap a star first.");
          setBusy(true);
          setError(null);
          const { error } = await api.PUT("/api/v1/orders/{id}/review", { params: { path: { id: orderId } }, body: { rating, comment: comment.trim() || undefined } });
          setBusy(false);
          if (error) return setError(describe(error));
          await queryClient.invalidateQueries({ queryKey: ["order", orderId, "review"] });
          onDone();
        }}
      >
        <fieldset className="grid gap-2">
          <legend className="mb-2 text-lg font-bold">How was {storeName}?</legend>
          <div className="flex items-center gap-3">
            <div className="-ml-1 flex" onMouseLeave={() => setHover(0)}>
              {[1, 2, 3, 4, 5].map((n) => (
                <label key={n} onMouseEnter={() => setHover(n)} className="cursor-pointer rounded-lg p-1 has-focus-visible:ring-2 has-focus-visible:ring-primary">
                  <input type="radio" name="rating" value={n} checked={rating === n} onChange={() => setRating(n)} className="sr-only" aria-label={`${n} ${n === 1 ? "star" : "stars"}: ${words[n]}`} />
                  <Star aria-hidden className={cn("size-8 transition-colors", n <= shown ? "fill-sun text-amber-500" : "text-border")} />
                </label>
              ))}
            </div>
            <span className="font-semibold" aria-hidden>
              {words[shown]}
            </span>
          </div>
        </fieldset>
        <div className="grid gap-2">
          <Label htmlFor="review-comment" className="text-sm font-semibold">
            Tell other buyers more (optional)
          </Label>
          <Textarea id="review-comment" value={comment} onChange={(e) => setComment(e.target.value)} maxLength={1000} placeholder="Was it as described? How was the delivery?" />
          <p className="text-[13px] text-muted-foreground">Everyone can see your review, with your first name and an initial. You can change it for 14 days.</p>
        </div>
        <ErrorAlert message={error} />
        <div className="flex gap-2">
          <Button type="submit" disabled={busy}>
            {review ? "Save changes" : "Post review"}
          </Button>
          {onCancel ? (
            <Button type="button" variant="ghost" onClick={onCancel}>
              Cancel
            </Button>
          ) : null}
        </div>
      </form>
    </Card>
  );
}

function ReplyForm({ reviewId, orderId }: { reviewId: string; orderId: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <form
      className="grid gap-3"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        setError(null);
        const { error } = await api.POST("/api/v1/vendor/reviews/{id}/reply", { params: { path: { id: reviewId } }, body: { text } });
        setBusy(false);
        if (error) return setError(describe(error));
        await queryClient.invalidateQueries({ queryKey: ["order", orderId, "review"] });
      }}
    >
      <Textarea value={text} onChange={(e) => setText(e.target.value)} required maxLength={1000} aria-label="Your reply" placeholder="Reply once. Everyone will see it." />
      <ErrorAlert message={error} />
      <Button type="submit" disabled={busy || !text.trim()} className="justify-self-start">
        <MessageSquareReply data-icon="inline-start" /> Reply
      </Button>
    </form>
  );
}
