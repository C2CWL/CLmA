import * as React from "react";
import { inertPreview, encodeDiagramSource, previewSandbox } from "./preview-policy";
import { useTranslation } from "react-i18next";

import { X } from "lucide-react";

import Markdown from "~/components/markdown/markdown";
import { Button } from "~/components/ui/button";
import { cn } from "~/lib/utils";

import { getCodePreviewLanguage } from "./code-preview-language";
import type { WorkbenchPanel } from "./workbench-context";

interface WorkbenchHostProps {
  panel: WorkbenchPanel;
  onClose: () => void;
  className?: string;
}

function diagramDocument(text: string) {
  const encoded = encodeDiagramSource(text);
  return `<!doctype html>
<html>
  <head>
    <meta charset="UTF-8" />
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' https://esm.sh; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <style>
      html, body {
        margin: 0;
        padding: 0;
        background: #ffffff;
        color: #1f2937;
        font-family: ui-sans-serif, system-ui, sans-serif;
      }
      #container {
        min-height: 100vh;
        box-sizing: border-box;
        padding: 16px;
        display: flex;
        justify-content: center;
      }
      #diagram {
        width: 100%;
      }
      #error {
        display: none;
        width: 100%;
        white-space: pre-wrap;
        color: #b91c1c;
        background: #fef2f2;
        border: 1px solid #fecaca;
        border-radius: 8px;
        padding: 12px;
        font-size: 12px;
      }
    </style>
  </head>
  <body>
    <div id="container">
      <div id="diagram"></div>
      <pre id="error"></pre>
    </div>
    <script type="module">
      import mermaid from "https://esm.sh/mermaid@11";

      const definition = decodeURIComponent("${encoded}");
      mermaid.initialize({ startOnLoad: false, securityLevel: "strict" });
      try {
        const token = Math.random().toString(36).slice(2);
        const { svg } = await mermaid.render("mermaid-" + token, definition.trim());
        const target = document.querySelector("#diagram");
        if (target) target.innerHTML = svg;
      } catch (cause) {
        const notice = document.querySelector("#error");
        if (notice) {
          notice.style.display = "block";
          notice.textContent = cause instanceof Error ? cause.message : String(cause);
        }
      }
    </script>
  </body>
</html>`;
}

function frameSource(kind: string | null, text: string) {
  switch (kind) {
    case "mermaid": return diagramDocument(text);
    case "html": return inertPreview(text);
    case "svg":
      return inertPreview(`<body style="margin:0;display:flex;align-items:center;justify-content:center;padding:16px;">${text}</body>`);
    default: return "";
  }
}

const tabs = [
  ["preview", "workbench.preview"],
  ["source", "workbench.source_code"],
] as const;

function Preview({ panel }: Pick<WorkbenchHostProps, "panel">) {
  const { t } = useTranslation();
  const { language, code: value } = panel.payload;
  const kind = getCodePreviewLanguage(typeof language === "string" ? language : "");
  const code = typeof value === "string" ? value : "";
  const available = kind !== null;
  const [mode, choose] = React.useState<"source" | "preview">("preview");
  React.useEffect(() => {
    choose(available ? "preview" : "source");
  }, [available, panel.payload]);
  const documentText = React.useMemo(() => frameSource(kind, code), [kind, code]);

  return (
    <div className="flex h-full min-h-0 flex-col">
      <div className="flex items-center gap-2 border-b px-3 py-2">
        {tabs.map(([id, label]) => (
          <Button
            key={id}
            type="button"
            size="sm"
            variant={mode === id ? "secondary" : "ghost"}
            disabled={id === "preview" ? !available : undefined}
            onClick={() => choose(id)}
          >
            {t(label)}
          </Button>
        ))}
      </div>

      <div className="flex-1 min-h-0">
        {mode === "preview" && available ? (
          kind === "markdown" ? (
            <div className="h-full overflow-auto p-4">
              <Markdown content={code} allowCodePreview={false} />
            </div>
          ) : (
            <iframe
              title={panel.title}
              sandbox={previewSandbox(kind)}
              srcDoc={documentText}
              className="h-full w-full border-0"
            />
          )
        ) : (
          <pre className="h-full overflow-auto bg-muted/30 p-4 text-xs">
            {code || t("workbench.empty_content")}
          </pre>
        )}
      </div>
    </div>
  );
}

function PayloadView({ panel }: { panel: WorkbenchPanel }) {
  return (
    <div className="h-full overflow-auto p-4">
      <div className="rounded-lg border bg-muted/30 p-3 text-xs">
        <pre>{JSON.stringify(panel.payload, null, 2)}</pre>
      </div>
    </div>
  );
}

export function WorkbenchHost({ panel, onClose, className }: WorkbenchHostProps) {
  const { t } = useTranslation();
  const Body = panel.type === "code-preview" ? Preview : PayloadView;

  return (
    <section className={cn("flex h-full min-h-0 flex-col border-l", className)}>
      <div className="flex items-center justify-between gap-2 border-b px-3 py-2">
        <div className="min-w-0">
          <div className="truncate font-medium text-sm">{panel.title}</div>
          <div className="truncate text-muted-foreground text-xs">
            {t("workbench.type_label", { type: panel.type })}
          </div>
        </div>
        <Button
          aria-label={t("workbench.close_panel")}
          type="button"
          size="icon-sm"
          variant="ghost"
          onClick={onClose}
        >
          <X className="size-4" />
        </Button>
      </div>

      <div className="flex-1 min-h-0">
        <Body panel={panel} />
      </div>
    </section>
  );
}
