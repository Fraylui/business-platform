/** Text as people search it: without accents, in lower case and without surrounding spaces. */
export function plainText(text: string): string {
  return text.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase().trim();
}

/** True when every word typed appears somewhere in the text, in any order and ignoring accents. */
export function hasAllWords(text: string, query: string): boolean {
  const words = plainText(query).split(/\s+/).filter(Boolean);
  const haystack = plainText(text);
  return words.every((word) => haystack.includes(word));
}
