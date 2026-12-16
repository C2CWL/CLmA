import { useMemo } from "react";

import { useSettingsStore } from "~/stores";
import type { AssistantProfile, Settings } from "~/types";

export interface UseCurrentAssistantResult {
  settings: Settings | null;
  assistants: AssistantProfile[];
  currentAssistantId: string | null;
  currentAssistant: AssistantProfile | null;
}

/** The selected assistant, falling back to the first one when the selection is missing. */
export function useCurrentAssistant(): UseCurrentAssistantResult {
  const settings = useSettingsStore((state) => state.settings);
  const assistants = settings?.assistants ?? [];
  const currentAssistantId = settings?.assistantId ?? null;

  const currentAssistant = useMemo(
    () => assistants.find((a) => a.id === currentAssistantId) ?? assistants[0] ?? null,
    [assistants, currentAssistantId],
  );

  return { settings, assistants, currentAssistantId, currentAssistant };
}
