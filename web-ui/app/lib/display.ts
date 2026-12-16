const DEFAULT_ASSISTANT_NAME = "默认助手";
const UNNAMED_MODEL_NAME = "未命名模型";

/** Trimmed value, or the fallback when it is missing or blank. */
export function getDisplayName(value: string | null | undefined, fallback: string): string {
  const trimmed = (value ?? "").trim();
  return trimmed === "" ? fallback : trimmed;
}

export function getAssistantDisplayName(name: string | null | undefined): string {
  return getDisplayName(name, DEFAULT_ASSISTANT_NAME);
}

/** Model display name, then model id, then a generic placeholder. */
export function getModelDisplayName(
  displayName: string | null | undefined,
  modelId: string | null | undefined,
): string {
  const named = (displayName ?? "").trim();
  return named !== "" ? named : getDisplayName(modelId, UNNAMED_MODEL_NAME);
}
