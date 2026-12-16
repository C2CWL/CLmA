import * as React from "react";
import { ChevronDown, ChevronRight, ChevronUp } from "lucide-react";

import { Card } from "~/components/ui/card";
import { cn } from "~/lib/utils";

interface ChainOfThoughtProps<T> extends React.ComponentProps<typeof Card> {
  steps: T[];
  collapsedVisibleCount?: number;
  collapsedAdaptiveWidth?: boolean;
  renderStep: (
    step: T,
    index: number,
    info: { isFirst: boolean; isLast: boolean },
  ) => React.ReactNode;
  collapseLabel?: React.ReactNode;
  showMoreLabel?: (hiddenCount: number) => React.ReactNode;
}

interface ChainOfThoughtStepBaseProps {
  icon?: React.ReactNode;
  label: React.ReactNode;
  extra?: React.ReactNode;
  onClick?: () => void;
  children?: React.ReactNode;
  contentVisible?: boolean;
  collapsedAdaptiveWidth?: boolean;
  className?: string;
  isFirst?: boolean;
  isLast?: boolean;
}

interface ChainOfThoughtStepProps extends ChainOfThoughtStepBaseProps {
  defaultExpanded?: boolean;
}

interface ControlledChainOfThoughtStepProps extends ChainOfThoughtStepBaseProps {
  expanded: boolean;
  onExpandedChange: (expanded: boolean) => void;
}

function ChainOfThought<T>({
  steps,
  collapsedVisibleCount = 2,
  collapsedAdaptiveWidth = false,
  renderStep,
  collapseLabel = "Collapse",
  showMoreLabel,
  className,
  ...props
}: ChainOfThoughtProps<T>) {
  const [expanded, toggle] = React.useReducer(value => !value, false);
  const overflow = steps.length - collapsedVisibleCount;
  const narrow = collapsedAdaptiveWidth && !expanded;
  const rows = !expanded && overflow > 0 ? steps.slice(-collapsedVisibleCount) : steps;
  const Arrow = expanded ? ChevronUp : ChevronDown;

  return (
    <Card
      className={cn(
        "gap-0 border-muted bg-muted/50 px-2 py-2 shadow-none",
        narrow && "w-fit max-w-full self-start",
        className,
      )}
      {...props}
    >
      {overflow > 0 && (
        <button
          type="button"
          className={cn(
            "text-primary hover:bg-muted/60 focus-visible:ring-ring/50 mb-1 flex items-center gap-2 rounded-md px-1 py-1 text-left text-sm outline-none focus-visible:ring-[3px]",
            narrow ? "w-fit self-start" : "w-full",
          )}
          onClick={toggle}
        >
          <span className="flex w-6 items-center justify-center">
            <Arrow className="size-4" />
          </span>
          <span>
            {expanded
              ? collapseLabel
              : (showMoreLabel?.(overflow) ?? `Show ${overflow} more steps`)}
          </span>
        </button>
      )}

      <div>
        {rows.map((step, index) => (
          <React.Fragment key={index}>
            {renderStep(step, index, {
              isFirst: index === 0,
              isLast: index === rows.length - 1,
            })}
          </React.Fragment>
        ))}
      </div>
    </Card>
  );
}

function ChainOfThoughtStep({
  defaultExpanded = false,
  contentVisible,
  ...props
}: ChainOfThoughtStepProps) {
  const [open, setOpen] = React.useState(defaultExpanded);
  return (
    <ControlledChainOfThoughtStep
      {...props}
      expanded={open}
      onExpandedChange={setOpen}
      contentVisible={contentVisible}
    />
  );
}

function ControlledChainOfThoughtStep({
  icon, label, extra, onClick, children, expanded, onExpandedChange,
  contentVisible, collapsedAdaptiveWidth, className, isFirst, isLast,
}: ControlledChainOfThoughtStepProps) {
  const visible = contentVisible ?? expanded;
  const fill = !collapsedAdaptiveWidth || visible;
  const width = fill ? "w-full" : "w-fit max-w-full";
  const activate = onClick ? () => onClick() : children ? () => onExpandedChange(!expanded) : undefined;
  const interactive = Boolean(activate);
  const Arrow = onClick ? ChevronRight : expanded ? ChevronUp : ChevronDown;
  const heading = (
    <>
      <span className={cn("min-w-0", fill && "flex-1")}>{label}</span>
      {extra}
      {interactive && <Arrow className="text-muted-foreground size-4" />}
    </>
  );

  const headerStyle = cn(
    "flex items-center gap-2 px-1 py-2 text-left",
    width,
    interactive && "cursor-pointer outline-none",
    className,
  );

  const containerStyle = cn(
    "flex gap-2 rounded-md",
    width,
    interactive && "hover:bg-muted/60 focus-within:ring-ring/50 focus-within:ring-[3px]",
  );

  const marker = icon ? (
    <div className="size-3.5">{icon}</div>
  ) : (
    <div className="bg-muted-foreground size-2 rounded-full" />
  );

  return (
    <div className={containerStyle}>
      <div
        className={cn("flex w-6 shrink-0 flex-col items-center", interactive && "cursor-pointer")}
        onClick={activate}
      >
        <div className={cn("h-2 w-px shrink-0", isFirst === false && "bg-border/80")} />
        <div className="flex h-5 shrink-0 items-center justify-center">{marker}</div>
        <div className={cn("w-px flex-1", isLast === false && "bg-border/80")} />
      </div>

      <div className={cn("min-w-0", fill && "flex-1")}>
        {activate ? (
          <button type="button" className={headerStyle} onClick={activate}>{heading}</button>
        ) : (
          <div className={headerStyle}>{heading}</div>
        )}

        {Boolean(children) && fill && (
          <div
            className={cn(
              "grid transition-all duration-200 ease-out",
              fill && "w-full",
            )}
            style={{ gridTemplateRows: visible ? "1fr" : "0fr" }}
          >
            <div className="overflow-hidden">
              <div className="px-1 pb-2 pt-1">{children}</div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

export { ChainOfThought, ChainOfThoughtStep, ControlledChainOfThoughtStep };

export type { ChainOfThoughtProps, ChainOfThoughtStepProps, ControlledChainOfThoughtStepProps };
