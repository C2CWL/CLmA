import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type Dispatch,
  type SetStateAction,
} from "react";

import api from "~/services/api";
import { EVENT_CONVERSATION_LIST_INVALIDATE, subscribeToEvent } from "~/services/events";
import type {
  ConversationDto,
  ConversationListDto,
  ConversationListInvalidateEventDto,
  PagedResult,
} from "~/types";

export interface UseConversationListOptions {
  currentAssistantId: string | null;
  routeId?: string | null;
  autoSelectFirst?: boolean;
  pageSize?: number;
  maxRefreshLimit?: number;
  /**
   * Folder filter: null = unfiled (default "chats" view), a folder id = that folder.
   * Passed to the backend as folderId ("none" for unfiled).
   */
  folderId?: string | null;
}

interface ConversationSummaryUpdate {
  id: string;
  title: string;
  isPinned: boolean;
  createAt: number;
  updateAt: number;
  isGenerating: boolean;
}

export interface UseConversationListResult {
  conversations: ConversationListDto[];
  activeId: string | null;
  setActiveId: Dispatch<SetStateAction<string | null>>;
  loading: boolean;
  error: string | null;
  hasMore: boolean;
  loadMore: () => void;
  refreshList: () => void;
  updateConversationSummary: (update: ConversationSummaryUpdate) => void;
}

const REFRESH_DEBOUNCE_MS = 250;
const LOAD_FAILED_TEXT = "加载会话失败";

const folderQuery = (folderId: string | null) => (folderId === null ? "none" : folderId);

/** Pinned conversations first, then most recently updated. */
function sortByPinAndRecency(items: ConversationListDto[]): ConversationListDto[] {
  return [...items].sort((a, b) => {
    if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
    return b.updateAt - a.updateAt;
  });
}

function fetchPage(offset: number, limit: number, folderId: string | null) {
  return api.get<PagedResult<ConversationListDto>>("conversations/paged", {
    searchParams: { offset, limit, folderId: folderQuery(folderId) },
  });
}

/**
 * Paged conversation list of the current assistant and folder, kept fresh by
 * "conversation_list_invalidate" events (debounced) and by explicit refreshes.
 */
export function useConversationList({
  currentAssistantId,
  routeId = null,
  autoSelectFirst = true,
  pageSize = 30,
  maxRefreshLimit = 100,
  folderId = null,
}: UseConversationListOptions): UseConversationListResult {
  const [conversations, setConversations] = useState<ConversationListDto[]>([]);
  const [activeId, setActiveId] = useState<string | null>(routeId ?? null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [hasMore, setHasMore] = useState(false);
  const [refreshToken, setRefreshToken] = useState(0);

  const nextOffset = useRef<number | null>(0);
  const assistantRef = useRef<string | null>(currentAssistantId);
  const folderRef = useRef<string | null>(folderId);
  const conversationsRef = useRef<ConversationListDto[]>([]);
  const lastAssistant = useRef<string | null>(null);
  const lastFolder = useRef<string | null>(folderId);
  const debounceTimer = useRef<number | null>(null);
  const generation = useRef(0);

  useEffect(() => {
    assistantRef.current = currentAssistantId;
  }, [currentAssistantId]);
  useEffect(() => {
    folderRef.current = folderId;
  }, [folderId]);
  useEffect(() => {
    conversationsRef.current = conversations;
  }, [conversations]);
  useEffect(
    () => () => {
      if (debounceTimer.current !== null) window.clearTimeout(debounceTimer.current);
      debounceTimer.current = null;
    },
    [],
  );

  const refreshList = useCallback(() => setRefreshToken((n) => n + 1), []);

  const scheduleRefresh = useCallback(() => {
    if (debounceTimer.current !== null) return;
    debounceTimer.current = window.setTimeout(() => {
      debounceTimer.current = null;
      refreshList();
    }, REFRESH_DEBOUNCE_MS);
  }, [refreshList]);

  useEffect(
    () =>
      subscribeToEvent<ConversationListInvalidateEventDto>(EVENT_CONVERSATION_LIST_INVALIDATE, (event) => {
        if (event.assistantId === assistantRef.current) scheduleRefresh();
      }),
    [scheduleRefresh],
  );

  const updateConversationSummary = useCallback((update: ConversationSummaryUpdate) => {
    setConversations((prev) =>
      sortByPinAndRecency(
        prev.map((item) =>
          item.id === update.id
            ? {
                ...item,
                title: update.title,
                isPinned: update.isPinned,
                createAt: update.createAt,
                updateAt: update.updateAt,
                isGenerating: update.isGenerating,
              }
            : item,
        ),
      ),
    );
  }, []);

  // First page, reloaded when the assistant, folder, route or refresh token changes.
  useEffect(() => {
    let alive = true;
    const assistantChanged = lastAssistant.current !== currentAssistantId;
    lastAssistant.current = currentAssistantId;
    const folderChanged = lastFolder.current !== folderId;
    lastFolder.current = folderId;
    const scopeChanged = assistantChanged || folderChanged;

    const alreadyLoaded = scopeChanged ? 0 : conversationsRef.current.length;
    // Refresh everything that is currently on screen, within bounds.
    const limit = Math.min(Math.max(pageSize, alreadyLoaded), maxRefreshLimit);
    const request = ++generation.current;
    const stale = () => !alive || request !== generation.current;
    const fresh = scopeChanged || alreadyLoaded === 0;

    if (fresh) {
      setLoading(true);
      setConversations([]);
      nextOffset.current = 0;
      setHasMore(false);
    }
    setError(null);

    fetchPage(0, limit, folderId)
      .then((page) => {
        if (stale()) return;
        if (fresh) {
          setConversations(sortByPinAndRecency(page.items));
        } else {
          setConversations((prev) => {
            const freshIds = new Set(page.items.map((item) => item.id));
            const olderTail = prev.slice(limit).filter((item) => !freshIds.has(item.id));
            return sortByPinAndRecency([...page.items, ...olderTail]);
          });
        }
        nextOffset.current = page.nextOffset ?? null;
        setHasMore(page.hasMore);

        if (routeId) {
          setActiveId(routeId);
          return;
        }
        setActiveId((current) => {
          if (current && page.items.some((item) => item.id === current)) return current;
          return autoSelectFirst ? (page.items[0]?.id ?? null) : null;
        });
      })
      .catch((err: Error) => {
        if (!stale()) setError(err.message || LOAD_FAILED_TEXT);
      })
      .finally(() => {
        if (!stale()) setLoading(false);
      });

    return () => {
      alive = false;
    };
  }, [autoSelectFirst, currentAssistantId, folderId, maxRefreshLimit, pageSize, refreshToken, routeId]);

  const loadMore = useCallback(() => {
    const offset = nextOffset.current;
    if (offset === null) return;
    const request = generation.current;

    fetchPage(offset, pageSize, folderRef.current)
      .then((page) => {
        if (request !== generation.current) return;
        setConversations((prev) => {
          const byId = new Map(prev.map((item) => [item.id, item]));
          for (const item of page.items) byId.set(item.id, item);
          return sortByPinAndRecency([...byId.values()]);
        });
        nextOffset.current = page.nextOffset ?? null;
        setHasMore(page.hasMore);
      })
      .catch(() => {
        if (request === generation.current) setHasMore(false);
      });
  }, [pageSize]);

  useEffect(() => {
    if (routeId) setActiveId(routeId);
  }, [routeId]);

  useEffect(() => {
    if (!routeId && !autoSelectFirst) setActiveId(null);
  }, [autoSelectFirst, routeId]);

  return {
    conversations,
    activeId,
    setActiveId,
    loading,
    error,
    hasMore,
    loadMore,
    refreshList,
    updateConversationSummary,
  };
}

export function toConversationSummaryUpdate(conversation: ConversationDto): ConversationSummaryUpdate {
  const { id, title, isPinned, createAt, updateAt, isGenerating } = conversation;
  return { id, title, isPinned, createAt, updateAt, isGenerating };
}
