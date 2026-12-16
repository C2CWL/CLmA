import type { StateCreator } from "zustand";

import type { AppStoreState, ChatInputSlice, Draft } from "~/stores/slices/types";
import type { UIMessagePart } from "~/types";

const blankDraft = (): Draft => ({
  text: "",
  parts: [],
  modeInjectionIds: [],
  lorebookIds: [],
});

/** Per-conversation composer drafts, kept in memory only. */
export const createChatInputSlice: StateCreator<AppStoreState, [], [], ChatInputSlice> = (set, get) => {
  const updateDraft = (conversationId: string, change: (draft: Draft) => Draft) =>
    set((state) => ({
      drafts: {
        ...state.drafts,
        [conversationId]: change(state.drafts[conversationId] ?? blankDraft()),
      },
    }));

  return {
    drafts: {},

    setText: (conversationId, text) => updateDraft(conversationId, (draft) => ({ ...draft, text })),

    addParts: (conversationId, parts) => {
      if (parts.length === 0) return;
      updateDraft(conversationId, (draft) => ({ ...draft, parts: [...draft.parts, ...parts] }));
    },

    removePartAt: (conversationId, index) =>
      set((state) => {
        const draft = state.drafts[conversationId];
        if (!draft || index < 0 || index >= draft.parts.length) return state;
        const parts = draft.parts.filter((_, i) => i !== index);
        return { drafts: { ...state.drafts, [conversationId]: { ...draft, parts } } };
      }),

    setPromptInjectionIds: (conversationId, ids) =>
      updateDraft(conversationId, (draft) => ({
        ...draft,
        modeInjectionIds: ids.modeInjectionIds,
        lorebookIds: ids.lorebookIds,
      })),

    getPromptInjectionIds: (conversationId) => {
      const draft = get().drafts[conversationId];
      return {
        modeInjectionIds: draft?.modeInjectionIds ?? [],
        lorebookIds: draft?.lorebookIds ?? [],
      };
    },

    clearDraft: (conversationId) =>
      set((state) => {
        if (!Object.prototype.hasOwnProperty.call(state.drafts, conversationId)) return state;
        const drafts = { ...state.drafts };
        delete drafts[conversationId];
        return { drafts };
      }),

    isEmpty: (conversationId) => {
      const draft = get().drafts[conversationId];
      return !draft || (draft.text.trim() === "" && draft.parts.length === 0);
    },

    getSubmitParts: (conversationId) => {
      const draft = get().drafts[conversationId];
      if (!draft) return [];
      if (draft.text.trim() === "") return draft.parts;
      const text: UIMessagePart = { type: "text", text: draft.text };
      return [text, ...draft.parts];
    },
  };
};
