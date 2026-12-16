import type { Settings, UIMessagePart } from "~/types";

type PromptIds = {
  modeInjectionIds: string[];
  lorebookIds: string[];
};

type DraftAction<Value> = (conversationId: string) => Value;

export interface Draft extends Partial<PromptIds> {
  text: string;
  parts: UIMessagePart[];
}

export interface SettingsSlice {
  settings: Settings | null;
  setSettings: (settings: Settings) => void;
}

export interface ChatInputSlice {
  drafts: Record<string, Draft>;
  setText: (conversationId: string, text: string) => void;
  addParts: (conversationId: string, parts: UIMessagePart[]) => void;
  removePartAt: (conversationId: string, index: number) => void;
  setPromptInjectionIds: (conversationId: string, ids: PromptIds) => void;
  getPromptInjectionIds: DraftAction<PromptIds>;
  clearDraft: DraftAction<void>;
  isEmpty: DraftAction<boolean>;
  getSubmitParts: DraftAction<UIMessagePart[]>;
}

export interface ClockSlice {
  clockOffset: number;
  setClockOffset: (serverTime: number) => void;
}

export type AppStoreState = SettingsSlice & ChatInputSlice & ClockSlice;
