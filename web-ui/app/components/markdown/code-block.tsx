import * as React from "react";
import type { ComponentProps, CSSProperties, HTMLAttributes } from "react";

import { Check, Copy, Download } from "lucide-react";
import { useTranslation } from "react-i18next";
import {
  bundledLanguages,
  createHighlighter,
  type BundledLanguage,
  type BundledTheme,
  type HighlighterGeneric,
  type ThemedToken,
} from "shiki";

import { getCodePreviewLanguage } from "~/components/workbench/code-preview-language";
import { Button } from "~/components/ui/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "~/components/ui/select";
import { copyTextToClipboard } from "~/lib/clipboard";
import { cn } from "~/lib/utils";

interface TokenizedCode {
  bg: string;
  fg: string;
  tokens: ThemedToken[][];
}

type Engine = HighlighterGeneric<BundledLanguage, BundledTheme>;
type Listener = (value: TokenizedCode) => void;

const palette = { light: "catppuccin-latte", dark: "catppuccin-mocha" } as const;
const engines = new Map<BundledLanguage, Engine | Promise<Engine>>();
const recent = new Map<string, TokenizedCode>();
const waiting = new Map<string, Set<Listener>>();

function plain(source: string): TokenizedCode {
  const tokens: ThemedToken[][] = [];
  for (const content of source.split("\n")) {
    tokens.push(content ? [{ content, color: "inherit" } as ThemedToken] : []);
  }
  return { tokens, fg: "inherit", bg: "transparent" };
}

function tokenize(engine: Engine, lang: BundledLanguage, source: string): TokenizedCode {
  const { tokens, fg, bg } = engine.codeToTokens(source, { lang, themes: palette });
  return { bg: bg ?? "transparent", fg: fg ?? "inherit", tokens };
}

function remember(id: string, value: TokenizedCode) {
  recent.delete(id);
  recent.set(id, value);
  if (recent.size > 200) {
    const first = recent.keys().next();
    if (!first.done) recent.delete(first.value);
  }
  return value;
}

function requestId(language: string, code: string) {
  return language + "\0" + code;
}

export function highlightCode(
  code: string,
  language: BundledLanguage,
  callback?: (result: TokenizedCode) => void,
): TokenizedCode | null {
  const id = requestId(language, code);
  const hit = recent.get(id);
  if (hit) return remember(id, hit);

  let engine = engines.get(language);
  if (!engine) {
    engine = createHighlighter({ themes: Object.values(palette), langs: [language] });
    engines.set(language, engine);
  }
  if ("codeToTokens" in engine) {
    return remember(id, tokenize(engine, language, code));
  }

  const listeners = waiting.get(id);
  if (listeners) {
    if (callback) listeners.add(callback);
    return null;
  }

  const queue = new Set<Listener>();
  if (callback) queue.add(callback);
  waiting.set(id, queue);

  function publish(value: TokenizedCode) {
    remember(id, value);
    waiting.delete(id);
    for (const notify of queue) notify(value);
  }

  void engine.then(loaded => {
    engines.set(language, loaded);
    publish(tokenize(loaded, language, code));
  }).catch(() => publish(plain(code)));
  return null;
}

function useHighlight(code: string, language: BundledLanguage | null) {
  const lang = code.length <= 12000 && language ? language : null;
  const [value, display] = React.useState(() =>
    (lang && highlightCode(code, lang)) || plain(code)
  );

  React.useEffect(() => {
    if (!lang) {
      display(plain(code));
      return;
    }
    const receive: Listener = result => display(result);
    const available = highlightCode(code, lang, receive);
    if (available) display(available);
    return () => {
      waiting.get(requestId(lang, code))?.delete(receive);
    };
  }, [code, lang]);
  return value;
}

const themeClasses = "dark:!bg-[var(--shiki-dark-bg)] dark:!text-[var(--shiki-dark)]";
const numbered = cn(
  "block before:mr-4 before:inline-block before:w-8 before:text-right before:font-mono before:text-muted-foreground/50 before:select-none before:content-[counter(line)] before:[counter-increment:line]",
);

function paint({ color, bgColor, content, fontStyle, htmlStyle }: ThemedToken, index: number) {
  const flags = fontStyle && fontStyle > 0 && fontStyle <= 7 ? fontStyle : 0;
  const style = {
    backgroundColor: bgColor,
    color,
    fontStyle: flags & 1 ? "italic" : undefined,
    fontWeight: flags & 2 ? "bold" : undefined,
    textDecoration: flags & 4 ? "underline" : undefined,
    ...htmlStyle,
  } as CSSProperties;
  return <span key={index} className={themeClasses} style={style}>{content}</span>;
}

const Source = React.memo(function Source({
  value, numbers, wrap,
}: { value: TokenizedCode; numbers: boolean; wrap: boolean }) {
  const whitespace = wrap ? "whitespace-pre-wrap" : "whitespace-pre";
  const counter = numbers && "[counter-increment:line_0] [counter-reset:line]";
  return (
    <pre
      style={{ backgroundColor: value.bg, color: value.fg }}
      className={cn("m-0 p-3 text-sm", whitespace, themeClasses)}
    >
      <code className={cn("font-mono leading-relaxed", counter)}>
        {value.tokens.map((line, index) => (
          <span key={index} className={numbers ? numbered : "block"}>
            {line.length ? line.map(paint) : "\n"}
          </span>
        ))}
      </code>
    </pre>
  );
});

type ContentProps = {
  language: BundledLanguage | null;
  code: string;
  wrapLines?: boolean;
  showLineNumbers?: boolean;
};

export function CodeBlockContent(props: ContentProps) {
  const { code, language, wrapLines = false, showLineNumbers = false } = props;
  const value = useHighlight(code, language);
  const overflow = wrapLines ? "overflow-y-auto overflow-x-hidden" : "overflow-auto";
  return (
    <div className={cn("code-block-content relative", overflow)}>
      <Source value={value} numbers={showLineNumbers} wrap={wrapLines} />
    </div>
  );
}

type DivProps = HTMLAttributes<HTMLDivElement>;

export function CodeBlockContainer(props: DivProps & { language: string }) {
  const { language, className, ...attributes } = props;
  const base = "code-block group relative w-full overflow-hidden rounded-lg border border-border";
  return <div data-language={language} className={cn(base, className)} {...attributes} />;
}

function section(base: string, { className, ...attributes }: DivProps) {
  return <div {...attributes} className={cn(base, className)} />;
}

export function CodeBlockActions(props: DivProps) {
  return section("code-block-actions", props);
}

export function CodeBlockTitle(props: DivProps) {
  return section("flex items-center gap-2", props);
}

export function CodeBlockHeader(props: DivProps) {
  return section("code-block-header", props);
}

export function CodeBlockLanguage(props: HTMLAttributes<HTMLSpanElement>) {
  return <span {...props} className={cn("code-block-language", props.className)} />;
}

const Snippet = React.createContext({ code: "", language: "text" });
type ButtonProps = ComponentProps<typeof Button>;

function Action({ className, ...attributes }: ButtonProps) {
  return (
    <Button
      size="xs"
      variant="ghost"
      type="button"
      className={cn("code-block-copy h-6 px-1.5", className)}
      {...attributes}
    />
  );
}

export type CodeBlockPreviewButtonProps = Omit<ButtonProps, "onClick"> & {
  onPreview: () => void;
};

export function CodeBlockPreviewButton(props: CodeBlockPreviewButtonProps) {
  const { t } = useTranslation("markdown");
  const { onPreview, children, ...attributes } = props;
  return (
    <Action aria-label={t("code_block.preview_code")} onClick={onPreview} {...attributes}>
      {children ?? <span>{t("code_block.preview")}</span>}
    </Action>
  );
}

export type CodeBlockCopyButtonProps = ButtonProps & {
  onCopy?: () => void;
  onError?: (error: Error) => void;
  timeout?: number;
};

export function CodeBlockCopyButton(props: CodeBlockCopyButtonProps) {
  const { children, timeout = 2000, onCopy, onError, ...attributes } = props;
  const { code } = React.useContext(Snippet);
  const { t } = useTranslation("markdown");
  const timer = React.useRef(0);
  const [copied, mark] = React.useState(false);
  const Icon = copied ? Check : Copy;

  React.useEffect(() => {
    return () => window.clearTimeout(timer.current);
  }, []);

  async function copy() {
    if (copied) return;
    try {
      await copyTextToClipboard(code);
      mark(true);
      onCopy?.();
      timer.current = window.setTimeout(() => mark(false), timeout);
    } catch (cause) {
      onError?.(cause as Error);
    }
  }

  return (
    <Action aria-label={t("code_block.copy_code")} onClick={copy} {...attributes}>
      {children ?? (
        <>
          <Icon className="size-3" />
          <span>{copied ? t("code_block.copied") : t("code_block.copy")}</span>
        </>
      )}
    </Action>
  );
}

function saveSource(code: string, language: string) {
  const extensions: Record<string, string> = {
    bash: "sh", shell: "sh", csharp: "cs", javascript: "js", kotlin: "kt",
    markdown: "md", plaintext: "txt", python: "py", typescript: "ts",
  };
  const name = language.trim().toLowerCase();
  const suffix = extensions[name] || name.replace(/[^a-z0-9]/g, "") || "txt";
  const file = new Blob([code], { type: "text/plain;charset=utf-8" });
  const href = window.URL.createObjectURL(file);
  const anchor = document.createElement("a");
  try {
    Object.assign(anchor, { href, download: `code.${suffix}` });
    document.body.append(anchor);
    anchor.click();
  } finally {
    anchor.remove();
    window.URL.revokeObjectURL(href);
  }
}

export type CodeBlockDownloadButtonProps = ButtonProps & {
  onDownload?: () => void;
  onError?: (error: Error) => void;
};

export function CodeBlockDownloadButton(props: CodeBlockDownloadButtonProps) {
  const { children, onDownload, onError, ...attributes } = props;
  const { t } = useTranslation("markdown");
  const snippet = React.useContext(Snippet);
  function download() {
    if (typeof window === "undefined") {
      onError?.(new Error(t("code_block.window_not_available")));
      return;
    }
    try {
      saveSource(snippet.code, snippet.language);
      onDownload?.();
    } catch (cause) {
      onError?.(cause as Error);
    }
  }
  return (
    <Action aria-label={t("code_block.download_code")} onClick={download} {...attributes}>
      {children ?? (
        <>
          <Download className="size-3" />
          <span>{t("code_block.download")}</span>
        </>
      )}
    </Action>
  );
}

export type CodeBlockLanguageSelectorProps = ComponentProps<typeof Select>;
export type CodeBlockLanguageSelectorTriggerProps = ComponentProps<typeof SelectTrigger>;
export type CodeBlockLanguageSelectorContentProps = ComponentProps<typeof SelectContent>;
export type CodeBlockLanguageSelectorValueProps = ComponentProps<typeof SelectValue>;
export type CodeBlockLanguageSelectorItemProps = ComponentProps<typeof SelectItem>;

export function CodeBlockLanguageSelector(props: CodeBlockLanguageSelectorProps) {
  return React.createElement(Select, props);
}

export function CodeBlockLanguageSelectorTrigger(props: CodeBlockLanguageSelectorTriggerProps) {
  const base = "h-7 border-none bg-transparent px-2 text-xs shadow-none";
  return <SelectTrigger size="sm" {...props} className={cn(base, props.className)} />;
}

export function CodeBlockLanguageSelectorContent(props: CodeBlockLanguageSelectorContentProps) {
  return <SelectContent {...props} align={props.align === undefined ? "end" : props.align} />;
}

export function CodeBlockLanguageSelectorValue(props: CodeBlockLanguageSelectorValueProps) {
  return React.createElement(SelectValue, props);
}

export function CodeBlockLanguageSelectorItem(props: CodeBlockLanguageSelectorItemProps) {
  return React.createElement(SelectItem, props);
}

type CodeBlockProps = DivProps & {
  code: string;
  language: string;
  onPreview?: () => void;
  showLineNumbers?: boolean;
  wrapLines?: boolean;
};

export function CodeBlock(props: CodeBlockProps) {
  const { code, language, onPreview, wrapLines, showLineNumbers, ...container } = props;
  const label = language || "text";
  const snippet = React.useMemo(() => ({ code, language: label }), [code, label]);
  const normalized = language.trim().toLowerCase();
  const lang = normalized && Object.hasOwn(bundledLanguages, normalized)
    ? normalized as BundledLanguage
    : null;
  const preview = getCodePreviewLanguage(language) && onPreview;
  const toolbar = (
    <CodeBlockHeader>
      <CodeBlockTitle>
        <CodeBlockLanguage>{label}</CodeBlockLanguage>
      </CodeBlockTitle>
      <CodeBlockActions>
        {preview ? <CodeBlockPreviewButton onPreview={preview} /> : null}
        <CodeBlockDownloadButton />
        <CodeBlockCopyButton />
      </CodeBlockActions>
    </CodeBlockHeader>
  );

  return (
    <Snippet.Provider value={snippet}>
      <CodeBlockContainer {...container} language={label}>
        {toolbar}
        <CodeBlockContent
          language={lang}
          code={code}
          wrapLines={wrapLines}
          showLineNumbers={showLineNumbers}
        />
      </CodeBlockContainer>
    </Snippet.Provider>
  );
}
