import { useState } from "react";
import { AudioLines, VolumeX } from "lucide-react";
import { useTranslation } from "react-i18next";

import { useFileUrl } from "~/lib/files";

export function AudioPart({ url }: { url: string }) {
  const { t } = useTranslation("message");
  const [broken, setBroken] = useState(false);
  const { url: audioUrl, failed } = useFileUrl(url);

  if (!url) return null;

  if (broken || failed) {
    return (
      <div className="flex items-center gap-2 rounded-md border border-destructive/50 bg-destructive/10 px-3 py-2 text-sm text-destructive">
        <VolumeX className="h-4 w-4" />
        <span>{t("media_part.audio_load_failed", { url })}</span>
      </div>
    );
  }

  return (
    <div className="my-2 max-w-md space-y-2 rounded-xl border border-muted bg-card p-3">
      <audio className="w-full" controls onError={() => setBroken(true)} preload="metadata" src={audioUrl} />
      <a
        className="text-muted-foreground inline-flex items-center gap-1 text-xs hover:underline"
        href={audioUrl}
        rel="noreferrer"
        target="_blank"
      >
        <AudioLines className="h-3.5 w-3.5" />
        {t("media_part.open_audio_in_new_window")}
      </a>
    </div>
  );
}
