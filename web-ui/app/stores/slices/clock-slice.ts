import type { StateCreator } from "zustand";

import type { AppStoreState, ClockSlice } from "~/stores/slices/types";

/** Difference between the phone clock and this browser, learned from server timestamps. */
export const createClockSlice: StateCreator<AppStoreState, [], [], ClockSlice> = (set) => {
  const setClockOffset = (serverTime: number) => {
    const offset = serverTime - Date.now();
    set({ clockOffset: offset });
  };
  return { clockOffset: 0, setClockOffset };
};
