import type { ComponentProps } from "react";
import { cn } from "~/lib/utils";
const baseClasses = ["bg-accent animate-pulse rounded-md"];
export function Skeleton(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn(baseClasses, className);
  return <div data-slot="skeleton" className={appearance} {...rest} />;
}
