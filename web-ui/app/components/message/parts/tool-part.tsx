import * as React from "react";
import type { TFunction } from "i18next";
import { useTranslation } from "react-i18next";
import {
  AudioLines,
  BookHeart,
  BookX,
  Check,
  Clipboard,
  ClipboardPaste,
  Clock3,
  Globe,
  Loader2,
  MessageCircleQuestion,
  Search,
  Send,
  Video,
  Wrench,
  X,
} from "lucide-react";

import Markdown from "~/components/markdown/markdown";
import { Button } from "~/components/ui/button";
import { Input } from "~/components/ui/input";
import {
  Drawer,
  DrawerContent,
  DrawerDescription,
  DrawerHeader,
  DrawerTitle,
} from "~/components/ui/drawer";
import { useIsMobile } from "~/hooks/use-mobile";
import { useFileUrl } from "~/lib/files";
import type { ToolPart as UIToolPart } from "~/types";

import { ControlledChainOfThoughtStep } from "../chain-of-thought";
import { AudioPart as AudioPartRenderer } from "./audio-part";
import { ImagePart as ImagePartRenderer } from "./image-part";
import { VideoPart as VideoPartRenderer } from "./video-part";

interface ToolPartProps {
  tool: UIToolPart;
  loading?: boolean;
  onToolApproval?: (toolCallId: string, approved: boolean, reason: string, answer?: string) => void | Promise<void>;
  isFirst?: boolean;
  isLast?: boolean;
}

function decode(source: string, fallback: unknown = {}): unknown {
  try {
    return JSON.parse(source);
  } catch {
    return fallback;
  }
}

function fields(value: unknown): Record<string, unknown> {
  return value && typeof value === "object" && !Array.isArray(value)
    ? value as Record<string, unknown>
    : {};
}

function stringValue(value: unknown) {
  return typeof value === "string" ? value : "";
}

function list(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}

function describe(toolName: string, input: Record<string, unknown>, t: TFunction) {
  const { action } = input;
  switch (toolName) {
    case "ask_user":
      return { icon: MessageCircleQuestion, title: t("tool_part.ask_user_title") };
    case "memory_tool":
      switch (action) {
        case "create":
          return { icon: BookHeart, title: t("tool_part.memory_create") };
        case "edit":
          return { icon: BookHeart, title: t("tool_part.memory_edit") };
        case "delete":
          return { icon: BookX, title: t("tool_part.memory_delete") };
      }
      break;
    case "clipboard_tool":
      if (action === "write") return { icon: ClipboardPaste, title: t("tool_part.clipboard_write") };
      if (action === "read") return { icon: Clipboard, title: t("tool_part.clipboard_read") };
      break;
    case "search_web": {
      const query = stringValue(input.query);
      return {
        icon: Search,
        title: query ? t("tool_part.search_web_with_query", { query }) : t("tool_part.search_web"),
      };
    }
    case "scrape_web":
      return { icon: Globe, title: t("tool_part.scrape_web") };
    case "get_time_info":
      return { icon: Clock3, title: t("tool_part.get_time_info") };
  }
  return {
    icon: toolName === "clipboard_tool" ? Clipboard : Wrench,
    title: t("tool_part.tool_call_with_name", { toolName }),
  };
}

function JsonView({ value }: { value: unknown }) {
  return (
    <pre className="max-h-64 overflow-auto rounded-md border bg-muted/30 p-3 text-xs">
      {JSON.stringify(value ?? {}, null, 2)}
    </pre>
  );
}

function resultLink(item: unknown, index: number) {
  const data = fields(item);
  const url = stringValue(data.url);
  if (!url) return null;
  const excerpt = stringValue(data.text);
  return (
    <a
      href={url}
      key={`${url}-${index}`}
      target="_blank"
      rel="noreferrer"
      className="block rounded-lg border border-muted bg-card p-3 hover:bg-muted/40"
    >
      <div className="line-clamp-1 font-medium text-sm">{stringValue(data.title) || url}</div>
      {excerpt && <div className="mt-1 line-clamp-3 text-muted-foreground text-xs">{excerpt}</div>}
      <div className="mt-2 line-clamp-1 text-primary text-xs">{url}</div>
    </a>
  );
}

function pageExcerpt(item: unknown, index: number) {
  if (!item || typeof item !== "object" || Array.isArray(item)) return null;
  const data = fields(item);
  const url = stringValue(data.url);
  return (
    <div className="space-y-2 rounded-lg border p-3" key={`${url}-${index}`}>
      <div className="line-clamp-1 text-muted-foreground text-xs">{url}</div>
      <div className="rounded-md border bg-muted/20 p-2">
        <Markdown className="text-sm" content={stringValue(data.content)} />
      </div>
    </div>
  );
}

type Output = UIToolPart["output"][number];

function fullResult(part: Output, index: number) {
  switch (part.type) {
    case "text":
      return <JsonView key={index} value={decode(part.text, part.text)} />;
    case "audio":
    case "video":
    case "image": {
      const Renderer = {
        audio: AudioPartRenderer,
        video: VideoPartRenderer,
        image: ImagePartRenderer,
      }[part.type];
      return <Renderer key={index} url={part.url} />;
    }
    default:
      return null;
  }
}

function details(tool: UIToolPart, input: unknown, result: unknown, t: TFunction) {
  const { output, toolName } = tool;
  const data = fields(result);
  if (output.length && toolName === "scrape_web") {
    const pages = list(data.urls);
    return pages.length
      ? <div className="space-y-3">{pages.map(pageExcerpt)}</div>
      : <JsonView value={result} />;
  }

  if (output.length && toolName === "search_web") {
    const query = stringValue(fields(input).query) || t("tool_part.empty");
    const answer = stringValue(data.answer);
    const links = list(data.items);
    return (
      <div className="space-y-3">
        <div className="text-sm">{t("tool_part.search_query_label", { query })}</div>
        {answer && (
          <div className="rounded-lg border bg-primary/5 p-3">
            <Markdown className="text-sm" content={answer} />
          </div>
        )}
        {links.length ? <div className="space-y-2">{links.map(resultLink)}</div> : <JsonView value={result} />}
      </div>
    );
  }

  const heading = "mb-1 text-muted-foreground text-xs";
  return (
    <div className="space-y-3">
      <div>
        <div className={heading}>{t("tool_part.parameters")}</div>
        <JsonView value={input} />
      </div>
      {output.length ? (
        <div className="space-y-2">
          <div className={heading}>{t("tool_part.result")}</div>
          {output.map(fullResult)}
        </div>
      ) : (
        <div className="text-muted-foreground text-sm">{t("tool_part.not_executed")}</div>
      )}
    </div>
  );
}

function ToolOutputImage({ url }: { url: string }) {
  const { url: src } = useFileUrl(url);
  return <img alt="" className="h-16 w-auto rounded border border-muted object-contain" src={src} />;
}

function thumbnail(part: Output, i: number) {
  if (part.type === "image") {
    return <ToolOutputImage key={i} url={part.url} />;
  }
  if (part.type !== "audio" && part.type !== "video") return null;
  const Symbol = part.type === "audio" ? AudioLines : Video;
  return (
    <span
      className="inline-flex items-center gap-1 rounded border border-muted bg-muted/30 px-2 py-1 text-muted-foreground text-xs"
      key={i}
    >
      <Symbol className="h-3 w-3" />
      {part.type}
    </span>
  );
}

function summary(tool: UIToolPart, action: unknown, url: unknown, result: unknown, t: TFunction) {
  const { toolName, approvalState, output } = tool;
  const data = fields(result);
  const memory = toolName === "memory_tool" && (action === "edit" || action === "create");
  const search = toolName === "search_web";
  const snippet = memory ? stringValue(data.content) : search ? stringValue(data.answer) : "";
  const count = search ? list(data.items).length : 0;
  const address = toolName === "scrape_web" && stringValue(url);
  const denied = approvalState.type === "denied";
  const media = output.map(thumbnail).filter(Boolean);
  if (!(snippet || count || address || denied || media.length)) return null;

  return (
    <div className="space-y-1">
      {(memory || snippet) && <div className="line-clamp-3 text-muted-foreground text-xs">{snippet}</div>}
      {count > 0 && (
        <div className="text-muted-foreground text-xs">{t("tool_part.search_results_count", { count })}</div>
      )}
      {address && <div className="line-clamp-2 text-muted-foreground text-xs">{address}</div>}
      {denied && (
        <div className="text-destructive text-xs">
          {approvalState.reason
            ? t("tool_part.denied_with_reason", { reason: approvalState.reason })
            : t("tool_part.denied")}
        </div>
      )}
      {media.length > 0 && <div className="flex flex-wrap gap-1">{media}</div>}
    </div>
  );
}

function stepHeader(title: string, Icon: typeof Wrench, loading = false) {
  return {
    label: <span className="text-foreground line-clamp-2 text-sm font-medium">{title}</span>,
    icon: loading
      ? <Loader2 className="h-4 w-4 animate-spin text-primary" />
      : <Icon className="h-4 w-4 text-primary" />,
  };
}

function awaitingApproval({ output, approvalState }: UIToolPart) {
  return !output.length && approvalState.type === "pending";
}

function Invocation({ tool, loading, onToolApproval, isFirst, isLast }: ToolPartProps) {
  const { t } = useTranslation("message");
  const mobile = useIsMobile();
  const [open, show] = React.useState(false);
  const [expanded, expand] = React.useState(true);
  const { input, output, toolName, toolCallId } = tool;
  const parameters = React.useMemo(() => decode(input), [input]);
  const result = React.useMemo(() => {
    const lines = output.flatMap(part => part.type === "text" ? [part.text] : []);
    return decode(lines.join("\n"));
  }, [output]);
  const args = fields(parameters);
  const { title, icon } = describe(toolName, args, t);
  const isPending = awaitingApproval(tool);

  function decision(approved: boolean) {
    return async (event: React.MouseEvent<HTMLButtonElement>) => {
      event.stopPropagation();
      if (!onToolApproval) return;
      const reason = approved ? "" : window.prompt(t("tool_part.deny_reason_prompt"), "");
      if (reason !== null) await onToolApproval(toolCallId, approved, reason);
    };
  }

  const controls = isPending && onToolApproval ? (
    <div className="flex items-center gap-1">
      {[false, true].map(approved => {
        const Mark = approved ? Check : X;
        return (
          <Button key={String(approved)} size="icon-xs" type="button" variant="secondary" onClick={decision(approved)}>
            <Mark className="h-3.5 w-3.5" />
          </Button>
        );
      })}
    </div>
  ) : isPending ? (
    <span className="text-xs text-muted-foreground">{t("tool_part.approval_in_app")}</span>
  ) : undefined;

  return (
    <>
      <ControlledChainOfThoughtStep
        {...stepHeader(title, icon, loading)}
        isFirst={isFirst}
        isLast={isLast}
        expanded={expanded}
        onExpandedChange={expand}
        extra={controls}
        onClick={isPending || output.length ? () => show(true) : undefined}
      >
        {summary(tool, args.action, args.url, result, t)}
      </ControlledChainOfThoughtStep>
      <Drawer open={open} onOpenChange={show} direction={mobile ? "bottom" : "right"}>
        <DrawerContent>
          <DrawerHeader>
            <DrawerTitle>{title}</DrawerTitle>
            <DrawerDescription>{t("tool_part.tool_name_label", { toolName })}</DrawerDescription>
          </DrawerHeader>
          <div className="flex-1 min-h-0 space-y-4 overflow-y-auto px-4 pb-6">
            {details(tool, parameters, result, t)}
          </div>
        </DrawerContent>
      </Drawer>
    </>
  );
}

function prompts(input: string) {
  return list(fields(decode(input)).questions).flatMap(value => {
    const item = fields(value);
    const id = stringValue(item.id);
    const label = stringValue(item.question);
    if (!id || !label) return [];
    return [{
      id,
      label,
      multiple: item.selection_type === "multi",
      options: list(item.options).filter((option): option is string => typeof option === "string"),
    }];
  });
}

type Draft = { text?: string; choices?: string[] };

function Questionnaire({ tool, loading, onToolApproval, isFirst, isLast }: ToolPartProps) {
  const { t } = useTranslation("message");
  const [expanded, expand] = React.useState(true);
  const [drafts, update] = React.useState<Record<string, Draft>>({});
  const questions = React.useMemo(() => prompts(tool.input), [tool.input]);
  const count = questions.length;
  const title = count > 1 ? t("tool_part.ask_user_questions_count", { count }) : questions[0]?.label ?? "...";
  const isPending = awaitingApproval(tool);
  const editable = isPending && onToolApproval;
  const state = tool.approvalState;
  const saved = React.useMemo(() => {
    if (state.type !== "answered") return null;
    return (fields(decode(state.answer)).answers || {}) as Record<string, string>;
  }, [state]);

  const entries = questions.map(({ id, multiple }) => {
    const { text = "", choices = [] } = drafts[id] ?? {};
    const parts = text.trim() ? choices.concat(text) : choices;
    return [id, multiple ? parts.join(", ") : text] as const;
  });
  const ready = count > 0 && entries.every(([, value]) => value.trim());

  function submit() {
    if (!ready || !onToolApproval) return;
    const answers = Object.fromEntries(entries);
    void onToolApproval(tool.toolCallId, true, "", JSON.stringify({ answers }));
  }

  function editor({ id, label, multiple, options }: typeof questions[number]) {
    const draft = drafts[id];
    function setText(text: string) {
      update(previous => ({ ...previous, [id]: { ...previous[id], text } }));
    }
    function choose(value: string) {
      if (!multiple) return setText(value);
      update(previous => {
        const current = previous[id]?.choices ?? [];
        const choices = current.includes(value)
          ? current.filter(entry => entry !== value)
          : current.concat(value);
        return { ...previous, [id]: { ...previous[id], choices } };
      });
    }

    return (
      <>
        {options.length > 0 && (
          <div className="flex flex-wrap gap-1.5">
            {options.map(option => {
              const pressed = multiple ? !!draft?.choices?.includes(option) : draft?.text === option;
              const color = pressed
                ? "border-primary bg-primary/10 text-primary"
                : "border-muted-foreground/30 text-muted-foreground hover:border-primary/50";
              return (
                <button
                  type="button"
                  key={option}
                  className={`rounded-full border px-3 py-1 text-xs transition-colors ${color}`}
                  aria-pressed={pressed}
                  onClick={() => choose(option)}
                >
                  {option}
                </button>
              );
            })}
          </div>
        )}
        <Input
          className="text-sm"
          placeholder={label}
          value={draft?.text ?? ""}
          onChange={event => setText(event.target.value)}
          onKeyDown={event => {
            if (!ready || event.shiftKey || event.key !== "Enter") return;
            event.preventDefault();
            submit();
          }}
        />
      </>
    );
  }

  return (
    <ControlledChainOfThoughtStep
      {...stepHeader(title, MessageCircleQuestion, loading)}
      isFirst={isFirst}
      isLast={isLast}
      expanded={expanded}
      onExpandedChange={expand}
    >
      <div className="space-y-3 w-full">
        {questions.map(question => (
          <div className="space-y-1.5" key={question.id}>
            {count > 1 && <div className="text-sm text-foreground">{question.label}</div>}
            {editable ? editor(question) : saved && (
              <div className="text-sm text-primary">{saved[question.id] || ""}</div>
            )}
          </div>
        ))}
        {isPending && !onToolApproval && (
          <p className="text-xs text-muted-foreground">{t("tool_part.approval_in_app")}</p>
        )}
        {editable && (
          <div className="flex justify-end">
            <Button disabled={!ready} onClick={submit} size="sm" variant="secondary">
              <Send className="mr-1.5 h-3.5 w-3.5" />
              {t("tool_part.ask_user_submit")}
            </Button>
          </div>
        )}
      </div>
    </ControlledChainOfThoughtStep>
  );
}

export function ToolPart(props: ToolPartProps) {
  const Step = props.tool.toolName === "ask_user" ? Questionnaire : Invocation;
  return <Step {...props} />;
}
