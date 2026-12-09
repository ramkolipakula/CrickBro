import {
  ArrowUp,
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Bubble,
  BubbleContent,
  Button,
  ButtonIcon,
  Card,
  CardContent,
  Input,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Chat-Conversation.screen.css";

export default function ChatConversation() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <div className="flex pb-20 flex-col grow shrink basis-[0%]">
          <header className="border-b flex relative px-4 justify-center items-center h-14">
            <button
              aria-label="Back"
              type="button"
              className="text-foreground flex absolute left-4 justify-center items-center size-9"
            >
              <ChevronLeft className="size-5" />
            </button>
            <h1 className="font-semibold text-base">Middle-over strategy</h1>
          </header>
          <main className="flex p-4 flex-col grow shrink gap-6 basis-[0%]">
            <div className="flex flex-col gap-2">
              <div className="flex justify-end">
                <Bubble
                  align="end"
                  className="bg-primary text-primary-foreground max-w-[85%]"
                >
                  <BubbleContent>
                    Why has India slowed down since the powerplay?
                  </BubbleContent>
                </Bubble>
              </div>
              <span className="text-right text-muted-foreground text-xs">
                10:42 AM
              </span>
            </div>
            <div className="flex flex-col gap-2">
              <div className="flex justify-start">
                <Bubble
                  align="start"
                  className="bg-muted text-foreground max-w-[90%]"
                >
                  <BubbleContent>
                    Australia tightened the middle overs with spin from both
                    ends. India scored 44 runs in overs 11–20, but lost Gill and
                    Iyer, so Kohli prioritized strike rotation.
                  </BubbleContent>
                </Bubble>
              </div>
              <span className="text-muted-foreground text-xs">10:43 AM</span>
              <Card className="max-w-[90%]">
                <CardContent className="py-3">
                  <p className="text-sm">
                    Key factor · Zampa conceded just 18 from 5 overs.
                  </p>
                </CardContent>
              </Card>
            </div>
            <div className="flex flex-wrap gap-2">
              <Button size="sm" variant="outline">
                Show over-by-over
              </Button>
              <Button size="sm" variant="outline">
                Compare with last match
              </Button>
            </div>
            <div className="border-t flex mt-auto pt-4 items-center gap-2">
              <Input defaultValue="" placeholder="Ask a follow-up…" />
              <Button size="icon" aria-label="Send message">
                <ButtonIcon icon={ArrowUp} className="size-4" />
              </Button>
            </div>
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
