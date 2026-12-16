import { Avatar, AvatarFallback, AvatarImage } from "~/components/ui/avatar";
import { useFileUrl } from "~/lib/files";
import type { AssistantAvatar } from "~/types";

export interface UIAvatarProps {
  name: string;
  avatar?: AssistantAvatar | null;
  size?: "default" | "sm" | "lg";
  className?: string;
}

export function UIAvatar(props: UIAvatarProps) {
  const { avatar, name, className, size = "default" } = props;
  const { url } = useFileUrl(avatar?.url?.trim());
  const label = avatar?.content?.trim() || (name.trim() || "A").charAt(0).toUpperCase();
  const key = [avatar?.type ?? "dummy", avatar?.url, avatar?.content, name].join(":");

  return (
    <Avatar key={key} className={className} size={size}>
      {url && <AvatarImage alt={name} src={url} />}
      <AvatarFallback>{label}</AvatarFallback>
    </Avatar>
  );
}
