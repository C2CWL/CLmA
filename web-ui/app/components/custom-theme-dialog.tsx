import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";

import { Button } from "~/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "~/components/ui/dialog";
import { Textarea } from "~/components/ui/textarea";
import type { CustomThemeCss } from "~/components/theme-provider";

const EDITOR_ROWS = 14;

const joinCss = (light: string, dark: string) => [light, dark].filter(Boolean).join("\n\n");

/** Splits the edited text into its :root block (light) and .dark / :root.dark block (dark). */
function splitThemeCss(text: string): CustomThemeCss {
  let light = text.match(/:root\s*\{[\s\S]*?\}/)?.[0]?.trim() ?? "";
  const dark = text.match(/(?:\.dark|:root\.dark)\s*\{[\s\S]*?\}/)?.[0]?.trim() ?? "";
  if (!light && !dark && text.trim()) light = text.trim();
  return { light, dark };
}

type CustomThemeDialogProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initialCss: CustomThemeCss;
  onSave: (css: CustomThemeCss) => void;
};

export function CustomThemeDialog({ open, onOpenChange, initialCss, onSave }: CustomThemeDialogProps) {
  const { t } = useTranslation();
  const [draft, setDraft] = useState(() => joinCss(initialCss.light, initialCss.dark));

  useEffect(() => {
    if (open) setDraft(joinCss(initialCss.light, initialCss.dark));
  }, [initialCss.light, initialCss.dark, open]);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85svh] max-w-3xl overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{t("custom_theme_dialog.title")}</DialogTitle>
          <DialogDescription>{t("custom_theme_dialog.description")}</DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-2">
            <div className="text-sm font-medium">{t("custom_theme_dialog.theme_variables")}</div>
            <Textarea
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              placeholder={t("custom_theme_dialog.theme_placeholder")}
              rows={EDITOR_ROWS}
              className="field-sizing-fixed h-56 max-h-56 overflow-y-auto font-mono text-xs"
            />
          </div>

          <div className="text-sm text-muted-foreground">
            {t("custom_theme_dialog.tip")}{" "}
            <a
              href="https://tweakcn.com/"
              target="_blank"
              rel="noopener noreferrer"
              className="text-primary hover:underline"
            >
              https://tweakcn.com/
            </a>
          </div>
        </div>

        <DialogFooter>
          <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
            {t("custom_theme_dialog.cancel")}
          </Button>
          <Button
            type="button"
            onClick={() => {
              onSave(splitThemeCss(draft));
              onOpenChange(false);
            }}
          >
            {t("custom_theme_dialog.save_and_apply")}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
