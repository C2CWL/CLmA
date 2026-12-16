import { useCallback, useEffect, useRef, useState, type Dispatch, type SetStateAction } from "react";

import api from "~/services/api";
import { EVENT_FOLDERS, subscribeToEvent } from "~/services/events";
import type { FolderDto, FolderListEventDto } from "~/types";

export interface UseFoldersResult {
  folders: FolderDto[];
  selectedFolderId: string | null;
  setSelectedFolderId: Dispatch<SetStateAction<string | null>>;
  loading: boolean;
  refreshFolders: () => Promise<void>;
  createFolder: (name: string) => Promise<FolderDto>;
  renameFolder: (id: string, name: string) => Promise<void>;
  deleteFolder: (id: string) => Promise<void>;
  moveConversationToFolder: (conversationId: string, folderId: string | null) => Promise<void>;
}

/**
 * Folders of the currently selected assistant, plus the folder selected in the sidebar.
 * Changing assistant clears the selection and reloads the list; "folders" events from any
 * client replace the list when they belong to the current assistant.
 *
 * @see app/src/main/java/com/clma/app/ui/pages/chat/ChatDrawerVM.kt
 */
export function useFolders(currentAssistantId: string | null): UseFoldersResult {
  const [folders, setFolders] = useState<FolderDto[]>([]);
  const [selectedFolderId, setSelectedFolderId] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  // Responses of older requests are ignored once a newer request has started.
  const latestRequest = useRef(0);
  const assistantRef = useRef<string | null>(currentAssistantId);
  useEffect(() => {
    assistantRef.current = currentAssistantId;
  }, [currentAssistantId]);

  const refreshFolders = useCallback(async () => {
    const request = ++latestRequest.current;
    setLoading(true);
    try {
      const list = await api.get<FolderDto[]>("folders");
      if (request === latestRequest.current) setFolders(list);
    } finally {
      if (request === latestRequest.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    setSelectedFolderId(null);
    void refreshFolders();
  }, [currentAssistantId, refreshFolders]);

  useEffect(
    () =>
      subscribeToEvent<FolderListEventDto>(EVENT_FOLDERS, (event) => {
        if (event.assistantId === assistantRef.current) setFolders(event.folders);
      }),
    [],
  );

  const createFolder = useCallback(
    async (name: string) => {
      const created = await api.post<FolderDto>("folders", { name });
      await refreshFolders();
      return created;
    },
    [refreshFolders],
  );

  const renameFolder = useCallback(
    async (id: string, name: string) => {
      await api.post<{ status: string }>("folders/" + id + "/rename", { name });
      await refreshFolders();
    },
    [refreshFolders],
  );

  const deleteFolder = useCallback(
    async (id: string) => {
      // The endpoint answers 204 with an empty body.
      await api.delete<Record<string, never>>("folders/" + id, {
        parseJson: (raw) => (raw ? JSON.parse(raw) : {}),
      });
      setSelectedFolderId((selected) => (selected === id ? null : selected));
      await refreshFolders();
    },
    [refreshFolders],
  );

  const moveConversationToFolder = useCallback(async (conversationId: string, folderId: string | null) => {
    await api.post<{ status: string }>("conversations/" + conversationId + "/folder", { folderId });
  }, []);

  return {
    folders,
    selectedFolderId,
    setSelectedFolderId,
    loading,
    refreshFolders,
    createFolder,
    renameFolder,
    deleteFolder,
    moveConversationToFolder,
  };
}
