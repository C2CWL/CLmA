const errorStyle = "rounded-md border border-destructive/30 bg-destructive/10 px-3 py-2 text-xs text-destructive";

export function PickerErrorAlert(props: { error: string | null }) {
  return props.error ? <div className={errorStyle}>{props.error}</div> : null;
}
