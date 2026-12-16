import type { StateCreator } from "zustand";

import type { AppStoreState, SettingsSlice } from "~/stores/slices/types";

/** Latest settings snapshot pushed by the phone over the events stream. */
export const createSettingsSlice: StateCreator<AppStoreState, [], [], SettingsSlice> = (set) => {
  return {
    settings: null,
    setSettings(settings) {
      set({ settings });
    },
  };
};
