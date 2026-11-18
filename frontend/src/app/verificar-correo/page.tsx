import type { Metadata } from "next";
import { Suspense } from "react";
import { ConfirmEmail } from "@/components/access/confirm-email";

// The link carries a secret, so it must never travel to other sites as a referrer.
export const metadata: Metadata = { referrer: "no-referrer" };

export default function ConfirmEmailPage() {
  return (
    <Suspense>
      <ConfirmEmail />
    </Suspense>
  );
}
