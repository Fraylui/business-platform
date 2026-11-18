import type { Metadata } from "next";
import { Suspense } from "react";
import { ResetPasswordForm } from "@/components/access/reset-password-form";

// The link carries a secret, so it must never travel to other sites as a referrer.
export const metadata: Metadata = { referrer: "no-referrer" };

export default function ResetPasswordPage() {
  return (
    <Suspense>
      <ResetPasswordForm />
    </Suspense>
  );
}
