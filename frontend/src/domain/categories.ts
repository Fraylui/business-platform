export interface CategoryOption {
  code: string;
  group: string;
  name: string;
  keywords: string[];
}

export interface CategoryGroup {
  group: string;
  categories: CategoryOption[];
}

function normalized(text: string): string {
  return text
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .toLowerCase()
    .trim();
}

/** Finds a category by its name, group or the everyday words people use for it. */
export function filterCategories(categories: CategoryOption[], query: string): CategoryOption[] {
  const words = normalized(query).split(/\s+/).filter(Boolean);
  if (words.length === 0) return categories;
  return categories.filter((category) => {
    const searchable = normalized([category.name, category.group, ...category.keywords].join(" "));
    return words.every((word) => searchable.includes(word));
  });
}

/** Keeps the order given by the server. */
export function groupCategories(categories: CategoryOption[]): CategoryGroup[] {
  const groups = new Map<string, CategoryOption[]>();
  for (const category of categories) {
    groups.set(category.group, [...(groups.get(category.group) ?? []), category]);
  }
  return Array.from(groups, ([group, members]) => ({ group, categories: members }));
}
