import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

import { useAppStore } from "~/stores/app-store";

/** Merges conditional class names and resolves conflicting Tailwind utilities. */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

/** Current time adjusted by the offset between this browser and the phone. */
export function serverNow(): number {
  return Date.now() + useAppStore.getState().clockOffset;
}

/** Last non-empty line that is a bold-only markdown line, without the asterisks. */
export function extractThinkingTitle(text: string): string | null {
  const lines = text.split(/\r?\n/);
  for (let i = lines.length - 1; i >= 0; i--) {
    const line = (lines[i] ?? "").trim();
    if (line === "") continue;
    const bold = /^\*\*(.+?)\*\*$/.exec(line);
    const title = bold?.[1]?.trim();
    if (title) return title;
  }
  return null;
}
