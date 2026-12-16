import * as React from "react";

import { useMutation } from "@tanstack/react-query";
import {
  Brain,
  BrainCircuit,
  ChevronDown,
  Lightbulb,
  LightbulbOff,
  LoaderCircle,
  Sparkles,
} from "lucide-react";
import { Slider as SliderPrimitive } from "radix-ui";
import { useTranslation } from "react-i18next";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { useCurrentModel } from "~/hooks/use-current-model";
import { usePickerPopover } from "~/hooks/use-picker-popover";
import { extractErrorMessage } from "~/lib/error";
import { cn } from "~/lib/utils";
import api from "~/services/api";
import { Button } from "~/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "~/components/ui/popover";

import { PickerErrorAlert } from "./picker-error-alert";

const scale = ["off", "auto", "low", "medium", "high", "xhigh", "max"] as const;
type Effort = (typeof scale)[number];

const symbols = {
  off: LightbulbOff,
  auto: Sparkles,
  low: Lightbulb,
  medium: Lightbulb,
  high: BrainCircuit,
  xhigh: Brain,
  max: Brain,
};

function trackPosition(index: number, inset: number) {
  const fraction = index / (scale.length - 1);
  return `calc(${inset}px + (100% - 28px) * ${fraction})`;
}

export interface ReasoningPickerButtonProps {
  disabled?: boolean;
  className?: string;
}

function effortControl(
  value: number,
  disabled: boolean,
  move: (index: number) => void,
  commit: (index: number) => void,
) {
  return (
    <SliderPrimitive.Root
      value={[value]}
      min={0}
      max={scale.length - 1}
      step={1}
      disabled={disabled}
      onValueChange={([index]) => move(index)}
      onValueCommit={([index]) => commit(index)}
      className="relative flex h-7 w-full touch-none items-center select-none data-[disabled]:opacity-50"
    >
      <SliderPrimitive.Track className="relative h-7 w-full grow overflow-hidden rounded-full bg-muted">
        <span
          aria-hidden="true"
          className="absolute left-0 h-full rounded-r-lg bg-primary/75"
          style={{ width: trackPosition(value, 28) }}
        />
        {scale.map((level, i) => (
          <span
            key={level}
            className={cn(
              "pointer-events-none absolute top-1/2 size-1.5 -translate-x-1/2 -translate-y-1/2 rounded-full",
              i <= value ? "bg-primary-foreground/60" : "bg-foreground/25",
            )}
            style={{ left: trackPosition(i, 14) }}
          />
        ))}
      </SliderPrimitive.Track>
      <SliderPrimitive.Thumb className="block size-7 shrink-0 rounded-lg border-2 border-primary bg-background shadow-md ring-ring/50 transition-[box-shadow] hover:ring-4 focus-visible:ring-4 focus-visible:outline-hidden disabled:pointer-events-none" />
    </SliderPrimitive.Root>
  );
}

export function ReasoningPickerButton({ disabled = false, className }: ReasoningPickerButtonProps) {
  const { t } = useTranslation("input");
  const { settings, currentAssistant } = useCurrentAssistant();
  const { currentModel } = useCurrentModel();

  const canUse = Boolean(settings && currentAssistant && !disabled);
  const supported = currentModel?.abilities?.includes("REASONING") ?? false;
  const { open, error, setError, popoverProps } = usePickerPopover(canUse);
  const saved = (currentAssistant?.reasoningLevel ?? "auto") as Effort;
  const index = Math.max(scale.indexOf(saved), 0);
  const [draft, move] = React.useState(index);

  React.useEffect(() => move(index), [index]);
  React.useEffect(() => {
    if (!(supported && canUse)) popoverProps.onOpenChange(false);
  }, [supported, canUse]);
  React.useEffect(() => {
    if (open) move(index);
  }, [open]);

  const { mutate, isPending: loading } = useMutation({
    mutationFn: (selection: { assistantId: string; reasoningLevel: Effort }) =>
      api.post<{ status: string }>("settings/assistant/thinking-budget", selection),
    onSuccess: () => setError(null),
    onError: cause => {
      setError(extractErrorMessage(cause, t("reasoning.update_failed")));
      move(index);
    },
  });

  if (!supported) return null;

  function commit(position: number) {
    if (currentAssistant) {
      mutate({ assistantId: currentAssistant.id, reasoningLevel: scale[position] });
    }
  }

  const effort = scale[draft] ?? saved;
  const SymbolIcon = symbols[effort];
  const copy = {
    off: [t("reasoning.presets.off.label"), t("reasoning.presets.off.description")],
    auto: [t("reasoning.presets.auto.label"), t("reasoning.presets.auto.description")],
    low: [t("reasoning.presets.low.label"), t("reasoning.presets.low.description")],
    medium: [t("reasoning.presets.medium.label"), t("reasoning.presets.medium.description")],
    high: [t("reasoning.presets.high.label"), t("reasoning.presets.high.description")],
    xhigh: [t("reasoning.presets.xhigh.label"), t("reasoning.presets.xhigh.description")],
    max: [t("reasoning.presets.max.label"), t("reasoning.presets.max.description")],
  };
  const [label, description] = copy[effort] ?? copy.auto;

  return (
    <Popover {...popoverProps}>
      <PopoverTrigger asChild>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          disabled={!canUse || loading}
          className={cn(
            "h-8 rounded-full px-2.5 text-sm font-normal text-muted-foreground hover:text-foreground",
            className,
          )}
        >
          <SymbolIcon className={cn("size-4", "size-3.5")} />
          <span className="hidden sm:block">{label}</span>
          <span className="hidden sm:block">
            {loading ? (
              <LoaderCircle className="size-3.5 animate-spin" />
            ) : (
              <ChevronDown className="size-3.5" />
            )}
          </span>
        </Button>
      </PopoverTrigger>

      <PopoverContent side="top" sideOffset={8} align="end" className="w-[min(92vw,20rem)] space-y-3 px-4 py-4">
        <PickerErrorAlert error={error} />

        <div className="flex items-center justify-between text-sm font-medium text-foreground">
          <span>{t("reasoning.faster")}</span>
          <span>{t("reasoning.smarter")}</span>
        </div>

        {effortControl(draft, disabled || loading, move, commit)}

        <div className="text-xs text-muted-foreground">
          <span className="font-medium text-foreground">{label}</span>
          {" · "}
          {description}
        </div>
      </PopoverContent>
    </Popover>
  );
}
