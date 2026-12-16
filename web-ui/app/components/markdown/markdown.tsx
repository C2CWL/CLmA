import * as React from "react";
import { useTranslation } from "react-i18next";
import { Streamdown } from "streamdown";
import { cjk } from "@streamdown/cjk";
import remarkGfm from "remark-gfm";
import remarkMath from "remark-math";
import rehypeKatex from "rehype-katex";
import { cn } from "~/lib/utils";
import { getCodePreviewLanguage } from "~/components/workbench/code-preview-language";
import { useOptionalWorkbench } from "~/components/workbench/workbench-context";
import { useSettingsStore } from "~/stores";
import { CodeBlock } from "./code-block";
import "katex/dist/katex.min.css";
import "katex/dist/contrib/mhchem.mjs";
import "./markdown.css";
import "streamdown/styles.css";

function delimitMath(source: string) {
  const ranges = Array.from(source.matchAll(/```[\s\S]*?```|`[^`\n]*`/g),
    match => ({ from: match.index, until: match.index + match[0].length }),
  );

  function convert(input: string, pattern: RegExp, fence: string) {
    let cursor = 0;
    return input.replace(pattern, (raw, formula, offset) => {
      while (cursor < ranges.length && ranges[cursor].until <= offset) cursor++;
      if (cursor < ranges.length && ranges[cursor].from <= offset) return raw;
      return fence + formula + fence;
    });
  }

  const inline = convert(source, /\\\((.+?)\\\)/g, "$");
  return convert(inline, /\\\[(.+?)\\\]/gs, "$$");
}

type MarkdownProps = {
  content: string;
  className?: string;
  onClickCitation?: (id: string) => void;
  allowCodePreview?: boolean;
  isAnimating?: boolean;
};

function linkText(value: React.ReactNode): string {
  if (Array.isArray(value)) return value.reduce<string>((text, child) => text + linkText(child), "");
  if (React.isValidElement<React.PropsWithChildren>(value)) return linkText(value.props.children);
  return typeof value === "number" || typeof value === "string" ? String(value) : "";
}

export default function Markdown({
  content,
  className,
  onClickCitation,
  allowCodePreview = true,
  isAnimating = false,
}: MarkdownProps) {
  const { t } = useTranslation("markdown");
  const workbench = useOptionalWorkbench();
  const displaySetting = useSettingsStore((state) => state.settings?.displaySetting);
  const source = React.useMemo(() => delimitMath(content), [content]);
  function preview(raw: string, code: string) {
    const language = getCodePreviewLanguage(raw);
    if (workbench && language && allowCodePreview) {
      const title = t("markdown.code_preview_title", { language: language.toUpperCase() });
      workbench.openPanel({ type: "code-preview", title, payload: { language, code } });
    }
  }

  return (
    <div className={cn("markdown", className)}>
      <Streamdown
        remarkPlugins={[remarkGfm, remarkMath]}
        rehypePlugins={[[rehypeKatex, { trust: false, strict: false }]]}
        plugins={{ cjk }}
        animated={{ animation: "fadeIn", sep: 'word', duration: 150 }}
        isAnimating={isAnimating}
        skipHtml
        controls={{code: false, mermaid: false}}
        components={{
          pre: ({ children }) => <>{children}</>,
          code: ({ className, children, ...props }) => {
            const language = className?.match(/language-([\w-]+)/)?.[1] ?? "";
            const code = String(children).replace(/\n$/, "");
            if (!language && !code.includes("\n")) {
              return <code className="inline-code" {...props}>{children}</code>;
            }
            return (
              <CodeBlock
                code={code}
                language={language}
                wrapLines={displaySetting?.codeBlockAutoWrap ?? false}
                showLineNumbers={displaySetting?.showLineNumbers ?? false}
                onPreview={allowCodePreview && workbench ? () => preview(language, code) : undefined}
              />
            );
          },
          a: ({ href, children, ...props }) => {
            const citation = /^citation,([\s\S]*)$/.exec(linkText(children).trim());
            const external = { href, target: "_blank", rel: "noopener noreferrer" };
            if (!citation || !href) return <a {...external} {...props}>{children}</a>;

            const domain = citation[1];
            const id = href.trim();
            const badge = { className: "citation-badge", title: domain };
            return id.length === 6 ? (
              <span {...badge} onClick={() => onClickCitation?.(id)}>{domain}</span>
            ) : (
              <a {...badge} {...external} {...props}>{domain}</a>
            );
          },
        }}
      >
        {source}
      </Streamdown>
    </div>
  );
}
