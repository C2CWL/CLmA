import { useState } from "react";
import { Video, VideoOff } from "lucide-react";
import { useTranslation } from "react-i18next";

import { useFileUrl } from "~/lib/files";

export function VideoPart({ url }: { url: string }) {
  const { t } = useTranslation("message");
  const [broken, setBroken] = useState(false);
  const { url: videoUrl, failed } = useFileUrl(url);

  if (!url) return null;

  if (broken || failed) {
    return (
      <div className="flex items-center gap-2 rounded-md border border-destructive/50 bg-destructive/10 px-3 py-2 text-sm text-destructive">
        <VideoOff className="h-4 w-4" />
        <span>{t("media_part.video_load_failed", { url })}</span>
      </div>
    );
  }

  return (
    <div className="my-2 max-w-md space-y-2">
      <video
        controls
        className="w-full rounded-md border border-muted bg-black/80"
        onError={() => setBroken(true)}
        preload="metadata"
        src={videoUrl}
      />
      <a
        className="text-muted-foreground inline-flex items-center gap-1 text-xs hover:underline"
        href={videoUrl}
        rel="noreferrer"
        target="_blank"
      >
        <Video className="h-3.5 w-3.5" />
        {t("media_part.open_video_in_new_window")}
      </a>
    </div>
  );
}
