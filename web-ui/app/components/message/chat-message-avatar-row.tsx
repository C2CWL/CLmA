import { useTranslation } from "react-i18next";

import { AIIcon } from "~/components/ui/ai-icon";
import { UIAvatar } from "~/components/ui/ui-avatar";
import { useSettingsStore } from "~/stores";
import type { AssistantProfile, MessageDto, ProviderModel } from "~/types";

export interface ChatMessageAvatarRowProps {
  message: MessageDto;
  hasMessageContent: boolean;
  loading: boolean;
  assistant?: AssistantProfile | null;
  model?: ProviderModel | null;
}

function identity(name: string, timestamp: string | null, right = false) {
  return (
    <div className={right ? "min-w-0 text-right" : "min-w-0"}>
      <div className="truncate text-sm font-medium text-foreground/90">{name}</div>
      {timestamp && <div className="truncate text-xs text-muted-foreground/80">{timestamp}</div>}
    </div>
  );
}

export function ChatMessageAvatarRow({
  message,
  hasMessageContent,
  loading,
  assistant,
  model,
}: ChatMessageAvatarRowProps) {
  const { t, i18n } = useTranslation(["common", "page"]);
  const preferences = useSettingsStore((state) => state.settings?.displaySetting);

  if (!hasMessageContent) {
    return null;
  }

  const time = Date.parse(message.createdAt);
  const stamp = Number.isFinite(time)
    ? new Intl.DateTimeFormat(i18n.language || undefined, {
        dateStyle: "medium", timeStyle: "medium",
      }).format(time)
    : null;

  if (message.role === "USER") {
    if (!preferences?.showUserAvatar) {
      return null;
    }

    const nickname =
      preferences.userNickname.trim() ||
      t("page:conversations.user.default_name", { defaultValue: "User" });

    return (
      <div className="flex w-full justify-end">
        <div className="flex items-center gap-2">
          {identity(nickname, stamp, true)}
          <UIAvatar name={nickname} avatar={preferences.userAvatar} className="size-9" />
        </div>
      </div>
    );
  }

  if (message.role !== "ASSISTANT" || !model) {
    return null;
  }

  const withName = preferences?.showModelName === true;
  const withIcon = preferences?.showModelIcon !== false;
  if (!(withName || withIcon)) return null;

  const personal = assistant?.useAssistantAvatar === true;
  const name = (personal ? assistant?.name?.trim() : model.displayName.trim() || model.modelId.trim())
    || t("common:quick_jump.role_assistant", { defaultValue: "Assistant" });
  const portrait = personal ? (
    <UIAvatar name={name} avatar={assistant?.avatar} className="size-9" />
  ) : (
    <AIIcon
      name={model.modelId}
      size={36}
      loading={loading}
      className="bg-secondary"
      imageClassName="h-[72%] w-[72%]"
    />
  );

  return (
    <div className="flex w-full justify-start">
      <div className="flex min-w-0 items-center gap-2">
        {withIcon && portrait}
        {withName && identity(name, stamp)}
      </div>
    </div>
  );
}
