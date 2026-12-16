/** Keeps only non-empty strings from an unknown value; anything that is not an array gives []. */
export function safeStringArray(source: unknown): string[] {
  if (!Array.isArray(source)) return [];
  return source.filter((item): item is string => typeof item === "string" && item.length > 0);
}
