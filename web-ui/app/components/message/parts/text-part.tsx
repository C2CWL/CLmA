import Markdown from "~/components/markdown/markdown";

type TextOptions = {
  text: string;
  isAnimating?: boolean;
  onClickCitation?: (id: string) => void;
};

export function TextPart(options: TextOptions) {
  const { text: content, onClickCitation, isAnimating } = options;
  return content ? (
    <div data-part="text">
      <Markdown content={content} onClickCitation={onClickCitation} isAnimating={isAnimating} />
    </div>
  ) : null;
}
