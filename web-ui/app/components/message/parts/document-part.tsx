import { File, FileText } from "lucide-react";

import { useFileUrl } from "~/lib/files";

interface DocumentPartProps {
  url: string;
  fileName: string;
  mime: string;
}

const TEXT_DOCUMENT_MIMES = new Set([
  "application/pdf",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
]);

export function DocumentPart({ url, fileName, mime }: DocumentPartProps) {
  const { url: documentUrl } = useFileUrl(url);

  // Not downloadable yet (still loading or blocked): show the name only.
  if (!documentUrl) return <span className="text-sm text-muted-foreground">{fileName}</span>;

  const Icon = TEXT_DOCUMENT_MIMES.has(mime) ? FileText : File;
  return (
    <a
      className="my-2 inline-flex max-w-full items-center gap-2 rounded-full border border-muted bg-card px-3 py-1.5 text-sm hover:bg-muted/40"
      href={documentUrl}
      download={documentUrl.startsWith("blob:") ? fileName : undefined}
      rel="noreferrer"
      target="_blank"
    >
      <Icon className="h-4 w-4" />
      <span className="max-w-[320px] truncate">{fileName}</span>
    </a>
  );
}
