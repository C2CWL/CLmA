import type { ComponentProps } from "react";
import { Avatar as Parts } from "radix-ui";
import { cn } from "~/lib/utils";

export function Avatar(options: ComponentProps<typeof Parts.Root> & { size?: "sm" | "default" | "lg" }) {
  const { size = "default", className, ...rest } = options;
  const appearance = cn(
    "group/avatar relative flex size-8 shrink-0 overflow-hidden rounded-full select-none data-[size=lg]:size-10 data-[size=sm]:size-6",
    className,
  );
  return <Parts.Root data-slot="avatar" data-size={size} className={appearance} {...rest} />;
}

export function AvatarImage(options: ComponentProps<typeof Parts.Image>) {
  const { className, ...rest } = options;
  const appearance = cn("aspect-square size-full", className);
  return <Parts.Image data-slot="avatar-image" className={appearance} {...rest} />;
}

export function AvatarFallback(options: ComponentProps<typeof Parts.Fallback>) {
  const { className, ...rest } = options;
  const appearance = cn(
    "bg-muted text-muted-foreground flex size-full items-center justify-center rounded-full p-0.5 leading-none text-sm group-data-[size=sm]/avatar:text-xs group-data-[size=lg]/avatar:text-base",
    className,
  );
  return <Parts.Fallback data-slot="avatar-fallback" className={appearance} {...rest} />;
}

export function AvatarBadge(options: ComponentProps<"span">) {
  const { className, ...rest } = options;
  const appearance = cn(
    "bg-primary text-primary-foreground ring-background absolute right-0 bottom-0 z-10 inline-flex items-center justify-center rounded-full ring-2 select-none",
    "group-data-[size=sm]/avatar:size-2 group-data-[size=sm]/avatar:[&>svg]:hidden",
    "group-data-[size=default]/avatar:size-2.5 group-data-[size=default]/avatar:[&>svg]:size-2",
    "group-data-[size=lg]/avatar:size-3 group-data-[size=lg]/avatar:[&>svg]:size-2",
    className,
  );
  return <span data-slot="avatar-badge" className={appearance} {...rest} />;
}

export function AvatarGroup(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn(
    "*:data-[slot=avatar]:ring-background group/avatar-group flex -space-x-2 *:data-[slot=avatar]:ring-2",
    className,
  );
  return <div data-slot="avatar-group" className={appearance} {...rest} />;
}

export function AvatarGroupCount(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn(
    "bg-muted text-muted-foreground ring-background relative flex size-8 shrink-0 items-center justify-center rounded-full text-sm ring-2 group-has-data-[size=lg]/avatar-group:size-10 group-has-data-[size=sm]/avatar-group:size-6 [&>svg]:size-4 group-has-data-[size=lg]/avatar-group:[&>svg]:size-5 group-has-data-[size=sm]/avatar-group:[&>svg]:size-3",
    className,
  );
  return <div data-slot="avatar-group-count" className={appearance} {...rest} />;
}
