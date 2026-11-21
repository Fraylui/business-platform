"use client";

import { useEffect, useState } from "react";
import { api, errorMessage, type Branch, type MyAccess, type Permission } from "@/lib/api";

export interface BranchPlace {
  access: MyAccess;
  branches: Branch[];
}

/**
 * What a screen tied to one branch needs first: the person's access and the branches they may use, starting at the main
 * one. `can` answers for the business as a whole; branch-level checks stay on the server.
 */
export function useBranchPlace(businessId: string) {
  const [place, setPlace] = useState<BranchPlace | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: allowed });
        setBranchId((allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null);
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const can = (permission: Permission) => Boolean(place && (place.access.owner || permission in place.access.permissions));
  return { place, branchId, setBranchId, can, failure };
}
