import { create, type StateCreator } from "zustand";

import { createChatInputSlice } from "~/stores/slices/chat-input-slice";
import { createClockSlice } from "~/stores/slices/clock-slice";
import { createSettingsSlice } from "~/stores/slices/settings-slice";
import type { AppStoreState } from "~/stores/slices/types";

const initialize: StateCreator<AppStoreState> = (set, get, store) => {
  const settings = createSettingsSlice(set, get, store);
  const input = createChatInputSlice(set, get, store);
  const clock = createClockSlice(set, get, store);
  return { ...settings, ...input, ...clock };
};

export const useAppStore = create<AppStoreState>()(initialize);
export {
  useAppStore as useSettingsStore,
  useAppStore as useChatInputStore,
  useAppStore as useClockStore,
};

export type { AppStoreState, ChatInputSlice, ClockSlice, Draft, SettingsSlice } from "~/stores/slices/types";
