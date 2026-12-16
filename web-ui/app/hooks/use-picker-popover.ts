import { useEffect, useState } from "react";

/** Open state and error text for the input pickers; the popover cannot open while canUse is false. */
export function usePickerPopover(canUse: boolean) {
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!open) setError(null);
  }, [open]);

  const popoverProps = {
    open,
    onOpenChange: (nextOpen: boolean) => setOpen(canUse ? nextOpen : false),
  };

  return { open, setOpen, error, setError, popoverProps };
}
