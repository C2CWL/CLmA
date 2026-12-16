import type { ComponentProps } from "react";
import { cn } from "~/lib/utils";
function section(slot: string, layout: string) {
  return function CardSection({ className, ...attributes }: ComponentProps<"div">) {
    return <div data-slot={slot} className={cn(layout, className)} {...attributes} />;
  };
}
export const Card = section(
  "card",
  "bg-card text-card-foreground flex flex-col gap-6 rounded-xl border py-6 shadow-sm",
);
export const CardHeader = section(
  "card-header",
  "@container/card-header grid auto-rows-min grid-rows-[auto_auto] items-start gap-2 px-6 has-data-[slot=card-action]:grid-cols-[1fr_auto] [.border-b]:pb-6",
);
export const CardTitle = section("card-title", "leading-none font-semibold");
export const CardDescription = section("card-description", "text-muted-foreground text-sm");
export const CardAction = section(
  "card-action",
  "col-start-2 row-span-2 row-start-1 self-start justify-self-end",
);
export const CardContent = section("card-content", "px-6");
export const CardFooter = section("card-footer", "flex items-center px-6 [.border-t]:pt-6");
