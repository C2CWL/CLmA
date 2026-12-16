"use client"

import * as React from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { PanelLeftIcon } from "lucide-react"
import { Slot } from "radix-ui"

import { useIsMobile } from "~/hooks/use-mobile"
import { cn } from "~/lib/utils"
import { Button } from "~/components/ui/button"
import { Input } from "~/components/ui/input"
import { Separator } from "~/components/ui/separator"
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "~/components/ui/sheet"
import { Skeleton } from "~/components/ui/skeleton"
import {
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
} from "~/components/ui/tooltip"

type PanelControls = {
  state: "expanded" | "collapsed"
  open: boolean
  setOpen: (open: boolean) => void
  openMobile: boolean
  setOpenMobile: (open: boolean) => void
  isMobile: boolean
  toggleSidebar: () => void
}

const Panels = React.createContext<PanelControls | null>(null)

function useSidebar() {
  const controls = React.useContext(Panels)
  if (controls) return controls
  throw new Error("useSidebar must be used within a SidebarProvider.")
}

type WrapperProps = React.ComponentProps<"div"> & {
  defaultOpen?: boolean
  open?: boolean
  onOpenChange?: (open: boolean) => void
}

function usePanels({ defaultOpen = true, open, onOpenChange }: WrapperProps) {
  const mobile = useIsMobile()
  const [drawer, changeDrawer] = React.useState(false)
  const [local, changeLocal] = React.useState(defaultOpen)
  const expanded = open ?? local
  const commit = onOpenChange || changeLocal

  const resize = React.useCallback(
    (next: React.SetStateAction<boolean>) => {
      const visible = typeof next === "boolean" ? next : next(expanded)
      commit(visible)
      document.cookie = "sidebar_state=" + visible + "; path=/; max-age=604800"
    },
    [commit, expanded],
  )

  const toggle = React.useCallback(() => {
    if (mobile) changeDrawer((previous) => !previous)
    else resize(!expanded)
  }, [mobile, resize, expanded])

  React.useEffect(() => {
    function shortcut(e: KeyboardEvent) {
      if (e.key !== "b" || !(e.ctrlKey || e.metaKey)) return
      e.preventDefault()
      toggle()
    }
    window.addEventListener("keydown", shortcut)
    return () => window.removeEventListener("keydown", shortcut)
  }, [toggle])

  return React.useMemo<PanelControls>(
    () => ({
      state: expanded ? "expanded" : "collapsed",
      open: expanded,
      setOpen: resize,
      isMobile: mobile,
      openMobile: drawer,
      setOpenMobile: changeDrawer,
      toggleSidebar: toggle,
    }),
    [drawer, mobile, expanded, resize, toggle],
  )
}

function SidebarProvider({
  defaultOpen,
  open,
  onOpenChange,
  className,
  style,
  ...wrapper
}: WrapperProps) {
  const controls = usePanels({ defaultOpen, open, onOpenChange })
  const dimensions = {
    "--sidebar-width": "16rem",
    "--sidebar-width-icon": "3rem",
    ...style,
  } as React.CSSProperties

  return (
    <Panels.Provider value={controls}>
      <TooltipProvider delayDuration={0}>
        <div
          data-slot="sidebar-wrapper"
          style={dimensions}
          className={cn(
            "group/sidebar-wrapper has-data-[variant=inset]:bg-sidebar flex min-h-svh w-full",
            className,
          )}
          {...wrapper}
        />
      </TooltipProvider>
    </Panels.Provider>
  )
}

type PanelProps = React.ComponentProps<"div"> & {
  side?: "left" | "right"
  variant?: "sidebar" | "floating" | "inset"
  collapsible?: "offcanvas" | "icon" | "none"
}

function Sidebar({
  side = "left",
  variant = "sidebar",
  collapsible = "offcanvas",
  children,
  className,
  ...attributes
}: PanelProps) {
  const panel = useSidebar()
  if (collapsible === "none") {
    return (
      <div
        data-slot="sidebar"
        className={cn(
          "bg-sidebar text-sidebar-foreground flex h-full w-(--sidebar-width) flex-col",
          className,
        )}
        {...attributes}
      >
        {children}
      </div>
    )
  }
  if (panel.isMobile) {
    const dimensions = { "--sidebar-width": "18rem" } as React.CSSProperties
    return (
      <Sheet open={panel.openMobile} onOpenChange={panel.setOpenMobile} {...attributes}>
        <SheetContent
          side={side}
          style={dimensions}
          className="bg-sidebar text-sidebar-foreground w-(--sidebar-width) p-0 [&>button]:hidden"
          data-sidebar="sidebar"
          data-slot="sidebar"
          data-mobile="true"
        >
          <SheetHeader className="sr-only">
            <SheetTitle>Sidebar</SheetTitle>
            <SheetDescription>Displays the mobile sidebar.</SheetDescription>
          </SheetHeader>
          <div className="flex h-full w-full flex-col">{children}</div>
        </SheetContent>
      </Sheet>
    )
  }

  const padded = variant === "inset" || variant === "floating"
  const gap = cn(
    "relative w-(--sidebar-width) bg-transparent transition-[width] duration-200 ease-linear",
    "group-data-[collapsible=offcanvas]:w-0",
    "group-data-[side=right]:rotate-180",
    padded
      ? "group-data-[collapsible=icon]:w-[calc(var(--sidebar-width-icon)+(--spacing(4)))]"
      : "group-data-[collapsible=icon]:w-(--sidebar-width-icon)",
  )
  const position = cn(
    "fixed inset-y-0 z-10 hidden h-svh w-(--sidebar-width) transition-[left,right,width] duration-200 ease-linear md:flex",
    side === "left"
      ? "left-0 group-data-[collapsible=offcanvas]:left-[calc(var(--sidebar-width)*-1)]"
      : "right-0 group-data-[collapsible=offcanvas]:right-[calc(var(--sidebar-width)*-1)]",
    padded
      ? "p-2 group-data-[collapsible=icon]:w-[calc(var(--sidebar-width-icon)+(--spacing(4))+2px)]"
      : "group-data-[collapsible=icon]:w-(--sidebar-width-icon) group-data-[side=left]:border-r group-data-[side=right]:border-l",
    className,
  )
  return (
    <div
      data-slot="sidebar"
      data-side={side}
      data-variant={variant}
      data-state={panel.state}
      data-collapsible={panel.open ? "" : collapsible}
      className="group peer text-sidebar-foreground hidden md:block"
    >
      <div data-slot="sidebar-gap" className={gap} />
      <div data-slot="sidebar-container" className={position} {...attributes}>
        <div
          data-sidebar="sidebar"
          data-slot="sidebar-inner"
          className="bg-sidebar group-data-[variant=floating]:border-sidebar-border flex h-full w-full flex-col group-data-[variant=floating]:rounded-lg group-data-[variant=floating]:border group-data-[variant=floating]:shadow-sm"
        >
          {children}
        </div>
      </div>
    </div>
  )
}

function part(name: string, ...styles: Parameters<typeof cn>) {
  return {
    "data-slot": "sidebar-" + name,
    "data-sidebar": name,
    className: cn(...styles),
  }
}

function SidebarTrigger({
  onClick,
  className,
  ...options
}: React.ComponentProps<typeof Button>) {
  const controls = useSidebar()
  function activate(e: React.MouseEvent<HTMLButtonElement>) {
    onClick?.(e)
    controls.toggleSidebar()
  }
  return (
    <Button
      variant="ghost"
      size="icon"
      onClick={activate}
      {...part("trigger", "size-7", className)}
      {...options}
    >
      <PanelLeftIcon />
      <span className="sr-only">Toggle Sidebar</span>
    </Button>
  )
}

function SidebarRail({ className, ...options }: React.ComponentProps<"button">) {
  const controls = useSidebar()
  const rail = part(
    "rail",
    "hover:after:bg-sidebar-border absolute inset-y-0 z-20 hidden w-4 -translate-x-1/2 transition-all ease-linear group-data-[side=left]:-right-4 group-data-[side=right]:left-0 after:absolute after:inset-y-0 after:left-1/2 after:w-[2px] sm:flex",
    "in-data-[side=left]:cursor-w-resize in-data-[side=right]:cursor-e-resize",
    "[[data-side=left][data-state=collapsed]_&]:cursor-e-resize [[data-side=right][data-state=collapsed]_&]:cursor-w-resize",
    "hover:group-data-[collapsible=offcanvas]:bg-sidebar group-data-[collapsible=offcanvas]:translate-x-0 group-data-[collapsible=offcanvas]:after:left-full",
    "[[data-side=left][data-collapsible=offcanvas]_&]:-right-2",
    "[[data-side=right][data-collapsible=offcanvas]_&]:-left-2",
    className,
  )
  return (
    <button
      {...rail}
      title="Toggle Sidebar"
      aria-label="Toggle Sidebar"
      tabIndex={-1}
      onClick={controls.toggleSidebar}
      {...options}
    />
  )
}

function SidebarInset({ className, ...main }: React.ComponentProps<"main">) {
  const layout = cn(
    "bg-background relative flex w-full flex-1 flex-col",
    "md:peer-data-[variant=inset]:m-2 md:peer-data-[variant=inset]:ml-0 md:peer-data-[variant=inset]:rounded-xl md:peer-data-[variant=inset]:shadow-sm md:peer-data-[variant=inset]:peer-data-[state=collapsed]:ml-2",
    className,
  )
  return <main data-slot="sidebar-inset" className={layout} {...main} />
}

const iconHidden = "group-data-[collapsible=icon]:hidden"
const touchTarget = "after:absolute after:-inset-2 md:after:hidden"
const accessory = [
  "peer-data-[size=sm]/menu-button:top-1",
  "peer-data-[size=default]/menu-button:top-1.5",
  "peer-data-[size=lg]/menu-button:top-2.5",
  iconHidden,
]

function SidebarInput({ className, ...attributes }: React.ComponentProps<typeof Input>) {
  return (
    <Input
      {...part("input", "bg-background h-8 w-full shadow-none", className)}
      {...attributes}
    />
  )
}

function SidebarHeader({ className, ...attributes }: React.ComponentProps<"div">) {
  return <div {...part("header", "flex flex-col gap-2 p-2", className)} {...attributes} />
}

function SidebarFooter({ className, ...attributes }: React.ComponentProps<"div">) {
  return <div {...part("footer", "flex flex-col gap-2 p-2", className)} {...attributes} />
}

function SidebarSeparator({
  className,
  ...attributes
}: React.ComponentProps<typeof Separator>) {
  return (
    <Separator
      {...part("separator", "bg-sidebar-border mx-2 w-auto", className)}
      {...attributes}
    />
  )
}

function SidebarContent({ className, ...attributes }: React.ComponentProps<"div">) {
  return (
    <div
      {...part(
        "content",
        "flex min-h-0 flex-1 flex-col gap-2 overflow-auto group-data-[collapsible=icon]:overflow-hidden",
        className,
      )}
      {...attributes}
    />
  )
}

function SidebarGroup({ className, ...attributes }: React.ComponentProps<"div">) {
  return (
    <div
      {...part("group", "relative flex w-full min-w-0 flex-col p-2", className)}
      {...attributes}
    />
  )
}

function SidebarGroupContent({ className, ...attributes }: React.ComponentProps<"div">) {
  return <div {...part("group-content", "w-full text-sm", className)} {...attributes} />
}

function SidebarMenu({ className, ...attributes }: React.ComponentProps<"ul">) {
  return (
    <ul {...part("menu", "flex w-full min-w-0 flex-col gap-1", className)} {...attributes} />
  )
}

function SidebarMenuItem({ className, ...attributes }: React.ComponentProps<"li">) {
  return <li {...part("menu-item", "group/menu-item relative", className)} {...attributes} />
}

function SidebarMenuBadge({ className, ...attributes }: React.ComponentProps<"div">) {
  return (
    <div
      {...part(
        "menu-badge",
        "text-sidebar-foreground pointer-events-none absolute right-1 flex h-5 min-w-5 items-center justify-center rounded-md px-1 text-xs font-medium tabular-nums select-none",
        "peer-hover/menu-button:text-sidebar-accent-foreground peer-data-[active=true]/menu-button:text-sidebar-accent-foreground",
        accessory,
        className,
      )}
      {...attributes}
    />
  )
}

function SidebarMenuSub({ className, ...attributes }: React.ComponentProps<"ul">) {
  return (
    <ul
      {...part(
        "menu-sub",
        "border-sidebar-border mx-3.5 flex min-w-0 translate-x-px flex-col gap-1 border-l px-2.5 py-0.5",
        iconHidden,
        className,
      )}
      {...attributes}
    />
  )
}

function SidebarMenuSubItem({ className, ...attributes }: React.ComponentProps<"li">) {
  return (
    <li {...part("menu-sub-item", "group/menu-sub-item relative", className)} {...attributes} />
  )
}

type Slottable<Tag extends "button" | "div" | "a"> = React.ComponentProps<Tag> & {
  asChild?: boolean
}

function SidebarGroupLabel({ asChild, className, ...attributes }: Slottable<"div">) {
  const Label = asChild ? Slot.Root : "div"
  const label = part(
    "group-label",
    "text-sidebar-foreground/70 ring-sidebar-ring flex h-8 shrink-0 items-center rounded-md px-2 text-xs font-medium outline-hidden transition-[margin,opacity] duration-200 ease-linear focus-visible:ring-2 [&>svg]:size-4 [&>svg]:shrink-0",
    "group-data-[collapsible=icon]:-mt-8 group-data-[collapsible=icon]:opacity-0",
    className,
  )
  return <Label {...label} {...attributes} />
}

function SidebarGroupAction({ asChild, className, ...attributes }: Slottable<"button">) {
  const Action = asChild ? Slot.Root : "button"
  const action = part(
    "group-action",
    "text-sidebar-foreground ring-sidebar-ring hover:bg-sidebar-accent hover:text-sidebar-accent-foreground absolute top-3.5 right-3 flex aspect-square w-5 items-center justify-center rounded-md p-0 outline-hidden transition-transform focus-visible:ring-2 [&>svg]:size-4 [&>svg]:shrink-0",
    touchTarget,
    iconHidden,
    className,
  )
  return <Action {...action} {...attributes} />
}

function SidebarMenuAction({
  asChild,
  className,
  showOnHover,
  ...attributes
}: Slottable<"button"> & { showOnHover?: boolean }) {
  const Action = asChild ? Slot.Root : "button"
  const action = part(
    "menu-action",
    "text-sidebar-foreground ring-sidebar-ring hover:bg-sidebar-accent hover:text-sidebar-accent-foreground peer-hover/menu-button:text-sidebar-accent-foreground absolute top-1.5 right-1 flex aspect-square w-5 items-center justify-center rounded-md p-0 outline-hidden transition-transform focus-visible:ring-2 [&>svg]:size-4 [&>svg]:shrink-0",
    touchTarget,
    accessory,
    showOnHover &&
      "peer-data-[active=true]/menu-button:text-sidebar-accent-foreground group-focus-within/menu-item:opacity-100 group-hover/menu-item:opacity-100 data-[state=open]:opacity-100 md:opacity-0",
    className,
  )
  return <Action {...action} {...attributes} />
}

const menuStyle = cva(
  "peer/menu-button flex w-full items-center gap-2 overflow-hidden rounded-md p-2 text-left text-sm outline-hidden ring-sidebar-ring transition-[width,height,padding] hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-2 active:bg-sidebar-accent active:text-sidebar-accent-foreground disabled:pointer-events-none disabled:opacity-50 group-has-data-[sidebar=menu-action]/menu-item:pr-8 aria-disabled:pointer-events-none aria-disabled:opacity-50 data-[active=true]:bg-sidebar-accent data-[active=true]:font-medium data-[active=true]:text-sidebar-accent-foreground data-[state=open]:hover:bg-sidebar-accent data-[state=open]:hover:text-sidebar-accent-foreground group-data-[collapsible=icon]:size-8! group-data-[collapsible=icon]:p-2! [&>span:last-child]:truncate [&>svg]:size-4 [&>svg]:shrink-0",
  {
    variants: {
      variant: {
        default: "hover:bg-sidebar-accent hover:text-sidebar-accent-foreground",
        outline:
          "bg-background shadow-[0_0_0_1px_hsl(var(--sidebar-border))] hover:bg-sidebar-accent hover:text-sidebar-accent-foreground hover:shadow-[0_0_0_1px_hsl(var(--sidebar-accent))]",
      },
      size: {
        default: "h-8 text-sm",
        sm: "h-7 text-xs",
        lg: "h-12 text-sm group-data-[collapsible=icon]:p-0!",
      },
    },
  },
)

type EntryProps = Slottable<"button"> &
  VariantProps<typeof menuStyle> & {
    isActive?: boolean
    tooltip?: string | React.ComponentProps<typeof TooltipContent>
  }

function SidebarMenuButton({
  asChild,
  tooltip,
  size = "default",
  variant = "default",
  className,
  isActive = false,
  ...attributes
}: EntryProps) {
  const panel = useSidebar()
  const Entry = asChild ? Slot.Root : "button"
  const style = part("menu-button", menuStyle({ size, variant }), className)
  const entry = <Entry {...style} data-active={isActive} data-size={size} {...attributes} />
  if (!tooltip) return entry

  const content = typeof tooltip === "string" ? { children: tooltip } : tooltip
  const visible = !panel.isMobile && !panel.open
  return (
    <Tooltip>
      <TooltipTrigger asChild>{entry}</TooltipTrigger>
      <TooltipContent hidden={!visible} align="center" side="right" {...content} />
    </Tooltip>
  )
}

function SidebarMenuSubButton({
  asChild,
  size = "md",
  isActive = false,
  className,
  ...attributes
}: Slottable<"a"> & { size?: "sm" | "md"; isActive?: boolean }) {
  const Link = asChild ? Slot.Root : "a"
  const style = part(
    "menu-sub-button",
    "text-sidebar-foreground ring-sidebar-ring hover:bg-sidebar-accent hover:text-sidebar-accent-foreground active:bg-sidebar-accent active:text-sidebar-accent-foreground [&>svg]:text-sidebar-accent-foreground flex h-7 min-w-0 -translate-x-px items-center gap-2 overflow-hidden rounded-md px-2 outline-hidden focus-visible:ring-2 disabled:pointer-events-none disabled:opacity-50 aria-disabled:pointer-events-none aria-disabled:opacity-50 [&>span:last-child]:truncate [&>svg]:size-4 [&>svg]:shrink-0",
    "data-[active=true]:bg-sidebar-accent data-[active=true]:text-sidebar-accent-foreground",
    size === "sm" && "text-xs",
    size === "md" && "text-sm",
    iconHidden,
    className,
  )
  return <Link {...style} data-active={isActive} data-size={size} {...attributes} />
}

function SidebarMenuSkeleton({
  showIcon = false,
  className,
  ...attributes
}: React.ComponentProps<"div"> & { showIcon?: boolean }) {
  const [length] = React.useState(() => 50 + Math.trunc(40 * Math.random()))
  const dimensions = { "--skeleton-width": length + "%" } as React.CSSProperties
  return (
    <div
      {...part("menu-skeleton", "flex h-8 items-center gap-2 rounded-md px-2", className)}
      {...attributes}
    >
      {showIcon && <Skeleton data-sidebar="menu-skeleton-icon" className="size-4 rounded-md" />}
      <Skeleton
        style={dimensions}
        data-sidebar="menu-skeleton-text"
        className="h-4 max-w-(--skeleton-width) flex-1"
      />
    </div>
  )
}

export {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupAction,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarInput,
  SidebarInset,
  SidebarMenu,
  SidebarMenuAction,
  SidebarMenuBadge,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarMenuSkeleton,
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
  SidebarProvider,
  SidebarRail,
  SidebarSeparator,
  SidebarTrigger,
  useSidebar,
}
