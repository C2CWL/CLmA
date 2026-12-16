/** Human readable message of an unknown thrown value. */
export function extractErrorMessage(error: unknown, fallback: string): string {
  switch (true) {
    case error instanceof Error:
      return (error as Error).message;
    case typeof error === "string":
      return error as string;
    default:
      return fallback;
  }
}
