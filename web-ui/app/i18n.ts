import i18n from "i18next";
import { initReactI18next } from "react-i18next";

import enUSCommon from "./locales/en-US/common.json";
import enUSInput from "./locales/en-US/input.json";
import enUSMarkdown from "./locales/en-US/markdown.json";
import enUSMessage from "./locales/en-US/message.json";
import enUSPage from "./locales/en-US/page.json";
import zhCNCommon from "./locales/zh-CN/common.json";
import zhCNInput from "./locales/zh-CN/input.json";
import zhCNMarkdown from "./locales/zh-CN/markdown.json";
import zhCNMessage from "./locales/zh-CN/message.json";
import zhCNPage from "./locales/zh-CN/page.json";

type Language = "zh-CN" | "en-US";

const LANGUAGES: readonly Language[] = ["zh-CN", "en-US"];
const DEFAULT_LANGUAGE: Language = "zh-CN";
// Browser storage key for the chosen language; must stay unchanged.
const LANGUAGE_STORAGE_KEY = "lang";

const NAMESPACES = ["common", "input", "markdown", "message", "page"] as const;

const isLanguage = (value: string | null): value is Language =>
  value !== null && (LANGUAGES as readonly string[]).includes(value);

/** Saved choice first, otherwise Chinese for zh* browsers and English for the rest. */
function detectLanguage(): Language {
  if (typeof window === "undefined") return DEFAULT_LANGUAGE;
  const saved = window.localStorage.getItem(LANGUAGE_STORAGE_KEY);
  if (isLanguage(saved)) return saved;
  return window.navigator.language.startsWith("zh") ? "zh-CN" : "en-US";
}

void i18n.use(initReactI18next).init({
  resources: {
    "zh-CN": { common: zhCNCommon, input: zhCNInput, markdown: zhCNMarkdown, message: zhCNMessage, page: zhCNPage },
    "en-US": { common: enUSCommon, input: enUSInput, markdown: enUSMarkdown, message: enUSMessage, page: enUSPage },
  },
  lng: detectLanguage(),
  fallbackLng: DEFAULT_LANGUAGE,
  supportedLngs: [...LANGUAGES],
  defaultNS: "common",
  ns: [...NAMESPACES],
  interpolation: { escapeValue: false },
});

i18n.on("languageChanged", (language) => {
  if (typeof window !== "undefined") window.localStorage.setItem(LANGUAGE_STORAGE_KEY, language);
});

export default i18n;
