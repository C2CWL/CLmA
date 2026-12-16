import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";

import { Button } from "~/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "~/components/ui/card";
import { Input } from "~/components/ui/input";
import { extractErrorMessage } from "~/lib/error";
import { onWebAuthRequired, requestWebAuthToken } from "~/services/api";

/** Full-screen password prompt shown when the API answers 401. Reloads the page after a successful login. */
export function WebAuthGate() {
  const { t } = useTranslation();
  const [visible, setVisible] = useState(false);
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);

  useEffect(
    () =>
      onWebAuthRequired(() => {
        setVisible(true);
        setBusy(false);
        setError(null);
        setPassword("");
      }),
    [],
  );

  useEffect(() => {
    if (visible) inputRef.current?.focus();
  }, [visible]);

  const submit = useCallback(
    async (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      if (password === "") {
        setError(t("web_auth_gate.password_required"));
        return;
      }
      setBusy(true);
      setError(null);
      try {
        await requestWebAuthToken(password);
        setVisible(false);
        window.location.reload();
      } catch (failure) {
        setError(extractErrorMessage(failure, t("web_auth_gate.unlock_failed")));
      } finally {
        setBusy(false);
      }
    },
    [password, t],
  );

  if (!visible) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-[2px]">
      <Card className="w-full max-w-sm">
        <CardHeader>
          <CardTitle>{t("web_auth_gate.title")}</CardTitle>
          <CardDescription>{t("web_auth_gate.description")}</CardDescription>
        </CardHeader>
        <CardContent>
          <form className="space-y-3" onSubmit={submit}>
            <Input
              ref={inputRef}
              type="password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              placeholder={t("web_auth_gate.password_placeholder")}
              autoComplete="current-password"
              disabled={busy}
            />
            {error ? <p className="text-sm text-destructive">{error}</p> : null}
            <Button className="w-full" type="submit" disabled={busy}>
              {busy ? t("web_auth_gate.unlocking") : t("web_auth_gate.unlock")}
            </Button>
          </form>
        </CardContent>
      </Card>
    </div>
  );
}
