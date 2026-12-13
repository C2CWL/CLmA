import { useEffect, useState } from "react";
import api from "~/services/api";

function encodeUriPathSegment(segment: string) {
  try {
    return encodeURIComponent(decodeURIComponent(segment));
  } catch {
    return encodeURIComponent(segment);
  }
}

/**
 * Convert file URL to the correct API endpoint
 * - data: URLs are returned as-is (base64 encoded files)
 * - http/https URLs are returned as-is (external files)
 * - file:// URLs are extracted to relative paths and converted to /api/files/path/{path}
 * - Relative paths are converted to /api/files/path/{path}
 */
function resolveFileUrl(url: string): string | undefined {
  if (url.startsWith("data:")) {
    return url;
  }
  if (url.startsWith("http://") || url.startsWith("https://")) {
    return url;
  }

  // Handle file:// protocol URLs from Android
  if (url.startsWith("file://")) {
    // Extract path after /files/
    // Format: file:///data/user/0/package.name/files/upload/xxx
    const match = url.match(/file:\/\/.*?\/files\/(.+)/);
    if (match && match[1]) {
      return `/api/files/path/${match[1].split("/").map(encodeUriPathSegment).join("/")}`;
    }
    // Browser clients must not open a device path directly.
    return undefined;
  }
  if (/^[a-z][a-z\d+.-]*:/i.test(url)) return undefined;

  // Relative path - convert to API endpoint
  // Remove leading slash if present
  const path = url.startsWith("/") ? url.slice(1) : url;
  return `/api/files/path/${path.split("/").map(encodeURIComponent).join("/")}`;
}

/** Authenticate only the app's own file endpoint; never put bearer tokens in resource URLs. */
export function useFileUrl(url: string | null | undefined) {
  const resolved = url ? resolveFileUrl(url) : undefined;
  const managed = resolved?.startsWith("/api/files/") ? resolved : undefined;
  const [result, setResult] = useState<{ path: string; url?: string }>();
  useEffect(() => {
    if (!managed) return;
    const controller = new AbortController();
    let objectUrl: string | undefined;
    void api.getFile(managed.slice("/api/".length), controller.signal).then((blob) => {
      if (controller.signal.aborted) return;
      objectUrl = URL.createObjectURL(blob);
      setResult({ path: managed, url: objectUrl });
    }, () => {
      if (!controller.signal.aborted) setResult({ path: managed });
    });
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [managed]);
  return {
    url: managed ? (result?.path === managed ? result.url : undefined) : resolved,
    failed: !!managed && result?.path === managed && result?.url === undefined,
  };
}
