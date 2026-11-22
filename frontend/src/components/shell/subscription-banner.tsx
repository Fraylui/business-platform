"use client";

import { CircleAlert } from "lucide-react";
import { useEffect, useState } from "react";
import { noticeText, type Status } from "@/domain/subscription";
import { api, type SubscriptionNotice } from "@/lib/api";

const TONES = {
  calm: "border-rule bg-shelf-raised",
  warn: "border-warn bg-warn-wash",
  danger: "border-danger bg-shelf-raised",
} as const;

/** What the business owes, at the top of every screen: for the owner, and for everyone while the business is held. */
export function SubscriptionBanner({ businessId }: { businessId: string }) {
  const [notice, setNotice] = useState<{
    businessId: string;
    value: SubscriptionNotice | undefined;
  } | null>(null);

  useEffect(() => {
    let active = true;
    api.subscription(businessId).then(
      (value) => active && setNotice({ businessId, value }),
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const value = notice?.businessId === businessId ? notice.value : undefined;
  if (!value) return null;
  const message = noticeText({ ...value, status: value.status as Status });
  if (!message) return null;
  return (
    <div
      role={message.tone === "danger" ? "alert" : "status"}
      className="mx-auto w-full max-w-6xl px-4 pt-4 sm:px-10"
    >
      <div
        className={`flex items-start gap-3 rounded-xl border px-4 py-3 text-[14px] ${TONES[message.tone]}`}
      >
        <CircleAlert
          className={`mt-0.5 size-4 shrink-0 ${message.tone === "danger" ? "text-danger" : message.tone === "warn" ? "text-warn" : "text-ink-soft"}`}
          aria-hidden
        />
        <p>
          <span className="font-medium">{message.text}</span>{" "}
          <span className="text-ink-mid">{value.paymentInstructions}</span>
        </p>
      </div>
    </div>
  );
}
