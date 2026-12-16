import { useEffect } from "react";

import { EVENT_SETTINGS, subscribeToEvent } from "~/services/events";
import { useSettingsStore } from "~/stores/app-store";
import type { Settings } from "~/types";

/** Keeps the settings store in sync with "settings" events; mounted once at the root. */
export function useSettingsSubscription() {
  const setSettings = useSettingsStore((state) => state.setSettings);

  useEffect(
    () => subscribeToEvent<Settings>(EVENT_SETTINGS, (snapshot) => setSettings(snapshot)),
    [setSettings],
  );
}
