import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Badge,
  Button,
  ButtonIcon,
  Field,
  FieldDescription,
  FieldGroup,
  FieldLabel,
  Textarea,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Ask-AI-Analysis.screen.css";

export default function AskAIAnalysis() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <div className="flex pb-24 flex-col grow shrink min-h-screen basis-[0%]">
          <header className="border-b flex p-4 items-center gap-4">
            <Button size="icon" variant="ghost" aria-label="Back">
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-lg">Match analysis</h1>
          </header>
          <main className="flex px-4 py-6 flex-col grow shrink gap-6 basis-[0%]">
            <div className="flex flex-col items-start gap-3">
              <h2 className="font-semibold text-2xl">
                Get a deeper read on the game
              </h2>
              <Badge variant="secondary">India vs Australia · Live</Badge>
            </div>
            <div className="flex flex-col gap-3">
              <Button
                variant="outline"
                className="text-left whitespace-normal rounded-lg border p-4 justify-start w-full h-auto"
              >
                How should India pace the chase?
              </Button>
              <Button
                variant="outline"
                className="text-left whitespace-normal rounded-lg border p-4 justify-start w-full h-auto"
              >
                Which bowler is the biggest threat?
              </Button>
              <Button
                variant="outline"
                className="text-left whitespace-normal rounded-lg border p-4 justify-start w-full h-auto"
              >
                What changed after the powerplay?
              </Button>
            </div>
            <FieldGroup>
              <Field orientation="vertical">
                <FieldLabel htmlFor="your-question">Your question</FieldLabel>
                <Textarea
                  defaultValue=""
                  id="your-question"
                  placeholder="Ask about tactics, players or the match…"
                />
                <FieldDescription>
                  CrickBro answers with match data and context.
                </FieldDescription>
              </Field>
            </FieldGroup>
            <Button size="lg" className="w-full">
              Analyze match
            </Button>
          </main>
        </div>
        <nav
          aria-label="Main navigation"
          className="backdrop-blur-sm bg-background/80 border-x-border border-t border-t-border border-b-border flex fixed z-50 inset-x-0 bottom-0 pb-2"
        >
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <House className="size-5" />
            <span className="text-xs">Home</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <Clapperboard className="size-5" />
            <span className="text-xs">Reels</span>
          </button>
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <MessageCircle className="size-5" />
            <span className="text-xs">AI Chat</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <SquarePlay className="size-5" />
            <span className="text-xs">Streaming</span>
          </button>
        </nav>
      </div>
    </div>
  );
}
