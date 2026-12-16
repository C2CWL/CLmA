import type { ComponentProps } from "react";
import { Separator as Parts } from "radix-ui";
import { cn } from "~/lib/utils";

export function Separator(options: ComponentProps<typeof Parts.Root>) {
  const { decorative = true, orientation = "horizontal", className, ...rest } = options;
  const appearance = cn(
    "bg-border shrink-0 data-[orientation=horizontal]:h-px data-[orientation=horizontal]:w-full data-[orientation=vertical]:h-full data-[orientation=vertical]:w-px",
    className,
  );
  return (
    <Parts.Root
      data-slot="separator"
      orientation={orientation}
      decorative={decorative}
      className={appearance}
      {...rest}
    />
  );
}
