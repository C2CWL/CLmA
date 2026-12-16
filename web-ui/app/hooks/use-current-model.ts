import { useMemo } from "react";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import type { ProviderModel, ProviderProfile } from "~/types";

export interface UseCurrentModelResult {
  currentModelId: string | null;
  currentModel: ProviderModel | null;
  currentProvider: ProviderProfile | null;
}

/** The chat model of the current assistant (or the global one), together with its provider. */
export function useCurrentModel(): UseCurrentModelResult {
  const { settings, currentAssistant } = useCurrentAssistant();
  const currentModelId = currentAssistant?.chatModelId ?? settings?.chatModelId ?? null;

  const found = useMemo(() => {
    if (settings && currentModelId) {
      for (const provider of settings.providers) {
        const model = provider.models.find((m) => m.id === currentModelId);
        if (model) return { currentModel: model, currentProvider: provider };
      }
    }
    return { currentModel: null, currentProvider: null };
  }, [currentModelId, settings]);

  return { currentModelId, ...found };
}
