import type { ComponentProps } from "react";
import { DropdownMenu as Parts } from "radix-ui";
import { CheckIcon, ChevronRightIcon, CircleIcon } from "lucide-react";
import { cn } from "~/lib/utils";

export function DropdownMenu(options: ComponentProps<typeof Parts.Root>) {
  return <Parts.Root data-slot="dropdown-menu" {...options} />;
}

export function DropdownMenuPortal(options: ComponentProps<typeof Parts.Portal>) {
  return <Parts.Portal data-slot="dropdown-menu-portal" {...options} />;
}

export function DropdownMenuTrigger(options: ComponentProps<typeof Parts.Trigger>) {
  return <Parts.Trigger data-slot="dropdown-menu-trigger" {...options} />;
}

export function DropdownMenuGroup(options: ComponentProps<typeof Parts.Group>) {
  return <Parts.Group data-slot="dropdown-menu-group" {...options} />;
}

export function DropdownMenuRadioGroup(options: ComponentProps<typeof Parts.RadioGroup>) {
  return <Parts.RadioGroup data-slot="dropdown-menu-radio-group" {...options} />;
}

export function DropdownMenuSub(options: ComponentProps<typeof Parts.Sub>) {
  return <Parts.Sub data-slot="dropdown-menu-sub" {...options} />;
}

export function DropdownMenuSeparator(options: ComponentProps<typeof Parts.Separator>) {
  const { className, ...rest } = options;
  const appearance = cn("bg-border -mx-1 my-1 h-px", className);
  return <Parts.Separator data-slot="dropdown-menu-separator" className={appearance} {...rest} />;
}

export function DropdownMenuSubContent(options: ComponentProps<typeof Parts.SubContent>) {
  const { className, ...rest } = options;
  const appearance = cn(
    "bg-popover text-popover-foreground data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 data-[side=bottom]:slide-in-from-top-2 data-[side=left]:slide-in-from-right-2 data-[side=right]:slide-in-from-left-2 data-[side=top]:slide-in-from-bottom-2 z-50 min-w-[8rem] origin-(--radix-dropdown-menu-content-transform-origin) overflow-hidden rounded-md border p-1 shadow-lg",
    className,
  );
  return <Parts.SubContent data-slot="dropdown-menu-sub-content" className={appearance} {...rest} />;
}

export function DropdownMenuContent(options: ComponentProps<typeof Parts.Content>) {
  const { sideOffset = 4, className, ...rest } = options;
  const appearance = cn(
    "bg-popover text-popover-foreground data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 data-[side=bottom]:slide-in-from-top-2 data-[side=left]:slide-in-from-right-2 data-[side=right]:slide-in-from-left-2 data-[side=top]:slide-in-from-bottom-2 z-50 max-h-(--radix-dropdown-menu-content-available-height) min-w-[8rem] origin-(--radix-dropdown-menu-content-transform-origin) overflow-x-hidden overflow-y-auto rounded-md border p-1 shadow-md",
    className,
  );
  return (
    <Parts.Portal>
      <Parts.Content
        data-slot="dropdown-menu-content"
        sideOffset={sideOffset}
        className={appearance}
        {...rest}
      />
    </Parts.Portal>
  );
}

export function DropdownMenuItem(
  options: ComponentProps<typeof Parts.Item> & { inset?: boolean } & { variant?: "default" | "destructive" },
) {
  const { inset, variant = "default", className, ...rest } = options;
  const appearance = cn(
    "focus:bg-accent focus:text-accent-foreground data-[variant=destructive]:text-destructive data-[variant=destructive]:focus:bg-destructive/10 dark:data-[variant=destructive]:focus:bg-destructive/20 data-[variant=destructive]:focus:text-destructive data-[variant=destructive]:*:[svg]:!text-destructive [&_svg:not([class*='text-'])]:text-muted-foreground relative flex cursor-default items-center gap-2 rounded-sm px-2 py-1.5 text-sm outline-hidden select-none data-[disabled]:pointer-events-none data-[disabled]:opacity-50 data-[inset]:pl-8 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
    className,
  );
  return (
    <Parts.Item
      data-slot="dropdown-menu-item"
      data-inset={inset}
      data-variant={variant}
      className={appearance}
      {...rest}
    />
  );
}

export function DropdownMenuLabel(options: ComponentProps<typeof Parts.Label> & { inset?: boolean }) {
  const { inset, className, ...rest } = options;
  const appearance = cn("px-2 py-1.5 text-sm font-medium data-[inset]:pl-8", className);
  return <Parts.Label data-slot="dropdown-menu-label" data-inset={inset} className={appearance} {...rest} />;
}

export function DropdownMenuSubTrigger(
  options: ComponentProps<typeof Parts.SubTrigger> & { inset?: boolean },
) {
  const { inset, className, children, ...rest } = options;
  const appearance = cn(
    "focus:bg-accent focus:text-accent-foreground data-[state=open]:bg-accent data-[state=open]:text-accent-foreground [&_svg:not([class*='text-'])]:text-muted-foreground flex cursor-default items-center gap-2 rounded-sm px-2 py-1.5 text-sm outline-hidden select-none data-[inset]:pl-8 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
    className,
  );
  return (
    <Parts.SubTrigger
      data-slot="dropdown-menu-sub-trigger"
      data-inset={inset}
      className={appearance}
      {...rest}
    >
      {children}
      <ChevronRightIcon className="ml-auto size-4" />
    </Parts.SubTrigger>
  );
}

export function DropdownMenuShortcut(options: ComponentProps<"span">) {
  const { className, ...rest } = options;
  const appearance = cn("text-muted-foreground ml-auto text-xs tracking-widest", className);
  return <span data-slot="dropdown-menu-shortcut" className={appearance} {...rest} />;
}
function SelectionMark({ radio = false }: { radio?: boolean }) {
  return (
    <span className="pointer-events-none absolute left-2 flex size-3.5 items-center justify-center">
      <Parts.ItemIndicator>
        {radio ? <CircleIcon className="size-2 fill-current" /> : <CheckIcon className="size-4" />}
      </Parts.ItemIndicator>
    </span>
  );
}
export function DropdownMenuRadioItem(options: ComponentProps<typeof Parts.RadioItem>) {
  const { className, children, ...rest } = options;
  const appearance = cn(
    "focus:bg-accent focus:text-accent-foreground relative flex cursor-default items-center gap-2 rounded-sm py-1.5 pr-2 pl-8 text-sm outline-hidden select-none data-[disabled]:pointer-events-none data-[disabled]:opacity-50 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
    className,
  );
  return (
    <Parts.RadioItem data-slot="dropdown-menu-radio-item" className={appearance} {...rest}>
      <SelectionMark radio />
      {children}
    </Parts.RadioItem>
  );
}

export function DropdownMenuCheckboxItem(options: ComponentProps<typeof Parts.CheckboxItem>) {
  const { checked, className, children, ...rest } = options;
  const appearance = cn(
    "focus:bg-accent focus:text-accent-foreground relative flex cursor-default items-center gap-2 rounded-sm py-1.5 pr-2 pl-8 text-sm outline-hidden select-none data-[disabled]:pointer-events-none data-[disabled]:opacity-50 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
    className,
  );
  return (
    <Parts.CheckboxItem
      data-slot="dropdown-menu-checkbox-item"
      checked={checked}
      className={appearance}
      {...rest}
    >
      <SelectionMark />
      {children}
    </Parts.CheckboxItem>
  );
}
