import { createContext, useContext, useEffect, useState, type ReactNode } from "react";

export type ThemeMode = "dark" | "light" | "system";
export type Theme = ThemeMode;
export type ColorTheme = "default" | "claude" | "t3-chat" | "mono" | "bubblegum" | "custom";

export const COLOR_THEMES: ColorTheme[] = ["default", "claude", "t3-chat", "mono", "bubblegum", "custom"];

export type CustomThemeCss = {
  light: string;
  dark: string;
};

type ThemeProviderProps = {
  children: ReactNode;
  defaultTheme?: ThemeMode;
  defaultColorTheme?: ColorTheme;
  storageKey?: string;
};

type ThemeProviderState = {
  theme: ThemeMode;
  setTheme: (theme: ThemeMode) => void;
  colorTheme: ColorTheme;
  setColorTheme: (theme: ColorTheme) => void;
  customThemeCss: CustomThemeCss;
  setCustomThemeCss: (theme: CustomThemeCss) => void;
};

// localStorage keys are derived from storageKey; existing users' choices depend on them.
const DEFAULT_STORAGE_KEY = "vite-ui-theme";
const CUSTOM_STYLE_ELEMENT_ID = "rikkahub-custom-theme";

const ThemeProviderContext = createContext<ThemeProviderState>({
  theme: "system",
  colorTheme: "default",
  customThemeCss: { light: "", dark: "" },
  setTheme: () => null,
  setColorTheme: () => null,
  setCustomThemeCss: () => null,
});

const isThemeMode = (value: string | null): value is ThemeMode =>
  value === "light" || value === "dark" || value === "system";

const isColorTheme = (value: string | null): value is ColorTheme =>
  value !== null && (COLOR_THEMES as string[]).includes(value);

/** Drops Tailwind's @theme inline block and top-level body rules, which would leak outside the custom theme. */
function stripUnsupportedRules(css: string): string {
  return css
    .replace(/@theme\s+inline\s*\{[\s\S]*?\}/g, "")
    .replace(/(^|\n)\s*body\s*\{[\s\S]*?\}/g, "")
    .trim();
}

/**
 * Makes custom CSS apply only while the custom colour theme is active by rewriting its
 * :root / .dark selectors. CSS without such a selector is wrapped in one.
 */
function scopeCustomThemeCss(value: string, mode: "light" | "dark"): string {
  const css = stripUnsupportedRules(value.trim());
  if (css === "") return "";

  if (mode === "light") {
    const scoped = css.replace(
      /(^|\n)\s*:root(?!\.dark)(?!\[data-theme="custom"\])\s*\{/g,
      '$1:root[data-theme="custom"] {',
    );
    return /:root\[data-theme="custom"\]\s*\{/.test(scoped)
      ? scoped
      : ':root[data-theme="custom"] {\n' + css + "\n}";
  }

  const scoped = css
    .replace(/(^|\n)\s*:root\.dark(?!\[data-theme="custom"\])\s*\{/g, '$1:root.dark[data-theme="custom"] {')
    .replace(/(^|\n)\s*\.dark(?![a-zA-Z0-9_-])\s*\{/g, '$1:root.dark[data-theme="custom"] {');
  return /:root\.dark\[data-theme="custom"\]\s*\{/.test(scoped)
    ? scoped
    : ':root.dark[data-theme="custom"] {\n' + css + "\n}";
}

export function ThemeProvider({
  children,
  defaultTheme = "system",
  defaultColorTheme = "default",
  storageKey = DEFAULT_STORAGE_KEY,
  ...props
}: ThemeProviderProps) {
  const keys = {
    mode: storageKey,
    color: storageKey + "-color",
    customLight: storageKey + "-custom-light",
    customDark: storageKey + "-custom-dark",
  };

  const [theme, setThemeState] = useState<ThemeMode>(() => {
    const stored = localStorage.getItem(keys.mode);
    return isThemeMode(stored) ? stored : defaultTheme;
  });
  const [colorTheme, setColorThemeState] = useState<ColorTheme>(() => {
    const stored = localStorage.getItem(keys.color);
    return isColorTheme(stored) ? stored : defaultColorTheme;
  });
  const [customThemeCss, setCustomThemeCssState] = useState<CustomThemeCss>(() => ({
    light: localStorage.getItem(keys.customLight) ?? "",
    dark: localStorage.getItem(keys.customDark) ?? "",
  }));

  // Light/dark class on <html>; "system" follows and listens to the OS preference.
  useEffect(() => {
    const root = document.documentElement;
    const darkQuery = window.matchMedia("(prefers-color-scheme: dark)");
    const apply = () => {
      const resolved = theme === "system" ? (darkQuery.matches ? "dark" : "light") : theme;
      root.classList.remove("light", "dark");
      root.classList.add(resolved);
    };
    apply();
    if (theme !== "system") return;
    darkQuery.addEventListener("change", apply);
    return () => darkQuery.removeEventListener("change", apply);
  }, [theme]);

  useEffect(() => {
    document.documentElement.dataset.theme = colorTheme;
  }, [colorTheme]);

  useEffect(() => {
    const css = [scopeCustomThemeCss(customThemeCss.light, "light"), scopeCustomThemeCss(customThemeCss.dark, "dark")]
      .filter((part) => part !== "")
      .join("\n\n");
    const existing = document.getElementById(CUSTOM_STYLE_ELEMENT_ID);
    if (css === "") {
      existing?.remove();
      return;
    }
    const style = existing ?? document.createElement("style");
    style.id = CUSTOM_STYLE_ELEMENT_ID;
    style.textContent = css;
    if (!existing) document.head.appendChild(style);
  }, [customThemeCss.dark, customThemeCss.light]);

  const value: ThemeProviderState = {
    theme,
    colorTheme,
    customThemeCss,
    setTheme: (next) => {
      localStorage.setItem(keys.mode, next);
      setThemeState(next);
    },
    setColorTheme: (next) => {
      localStorage.setItem(keys.color, next);
      setColorThemeState(next);
    },
    setCustomThemeCss: (next) => {
      localStorage.setItem(keys.customLight, next.light);
      localStorage.setItem(keys.customDark, next.dark);
      setCustomThemeCssState(next);
    },
  };

  return (
    <ThemeProviderContext.Provider {...props} value={value}>
      {children}
    </ThemeProviderContext.Provider>
  );
}

export const useTheme = () => {
  const context = useContext(ThemeProviderContext);
  if (context === undefined) throw new Error("useTheme must be used within a ThemeProvider");
  return context;
};
