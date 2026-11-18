/** Uses the remembered business while the person still belongs to it, or else their first one. */
export function chooseActiveBusiness<T extends { id: string }>(businesses: T[], rememberedId: string | null): T | null {
  return businesses.find((business) => business.id === rememberedId) ?? businesses[0] ?? null;
}
