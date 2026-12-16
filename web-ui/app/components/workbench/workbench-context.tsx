import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from "react";

export interface WorkbenchPanel {
  type: string;
  title: string;
  payload: Record<string, unknown>;
}

interface WorkbenchContextValue {
  panel: WorkbenchPanel | null;
  openPanel: (panel: WorkbenchPanel) => void;
  closePanel: () => void;
}

const WorkbenchContext = createContext<WorkbenchContextValue | null>(null);

/** State holder for the side preview panel; create it in the page and pass it to WorkbenchProvider. */
export function useWorkbenchController(): WorkbenchContextValue {
  const [panel, setPanel] = useState<WorkbenchPanel | null>(null);
  const openPanel = useCallback((next: WorkbenchPanel) => setPanel(next), []);
  const closePanel = useCallback(() => setPanel(null), []);
  return useMemo(() => ({ panel, openPanel, closePanel }), [panel, openPanel, closePanel]);
}

export function WorkbenchProvider({ value, children }: { value: WorkbenchContextValue; children: ReactNode }) {
  return <WorkbenchContext.Provider value={value}>{children}</WorkbenchContext.Provider>;
}

export function useWorkbench(): WorkbenchContextValue {
  const value = useContext(WorkbenchContext);
  if (value === null) throw new Error("useWorkbench must be used inside WorkbenchProvider");
  return value;
}

export function useOptionalWorkbench(): WorkbenchContextValue | null {
  return useContext(WorkbenchContext);
}
