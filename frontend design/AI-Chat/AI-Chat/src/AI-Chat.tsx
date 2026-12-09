import {
  ChevronRight,
  Clapperboard,
  House,
  MessageCircle,
  Send,
  SquarePlay,
} from "lucide-react";
import {
  Button,
  ButtonIcon,
  InputGroup,
  InputGroupButton,
  InputGroupInput,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./AI-Chat.screen.css";

export default function AIChat() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="relative px-6 pt-12 pb-32 grow shrink min-h-screen basis-[0%]">
          <header className="mb-6">
            <h1 className="font-semibold text-3xl tracking-tight">
              Ask CrickBro
            </h1>
            <p className="text-muted-foreground mt-1">
              Your cricket brain, always on.
            </p>
          </header>
          <section className="rounded-lg bg-accent text-accent-foreground mb-6 p-4">
            <h2 className="font-semibold text-lg">
              Hey Arjun, what do you want to know?
            </h2>
            <p className="text-muted-foreground text-sm mt-1">
              I can break down a match, player or moment.
            </p>
          </section>
          <section
            aria-label="Suggested questions"
            className="grid mb-8 gap-3 grid-cols-2"
          >
            <Button
              variant="outline"
              className="text-left whitespace-normal text-sm leading-snug px-4 py-3 justify-start h-auto min-h-16"
            >
              Why did India lose wickets?
            </Button>
            <Button
              variant="outline"
              className="text-left whitespace-normal text-sm leading-snug px-4 py-3 justify-start h-auto min-h-16"
            >
              Explain the field setting
            </Button>
            <Button
              variant="outline"
              className="text-left whitespace-normal text-sm leading-snug px-4 py-3 justify-start h-auto min-h-16"
            >
              Compare Kohli and Smith
            </Button>
            <Button
              variant="outline"
              className="text-left whitespace-normal text-sm leading-snug px-4 py-3 justify-start h-auto min-h-16"
            >
              What is a doosra?
            </Button>
          </section>
          <section>
            <h2 className="font-semibold text-lg mb-3">Recent chats</h2>
            <div className="border-b flex py-4 justify-between items-center gap-3">
              <div className="grow shrink min-w-0 basis-[0%]">
                <p className="font-medium text-ellipsis whitespace-nowrap text-sm leading-5 overflow-hidden">
                  India’s middle-over strategy
                </p>
                <p className="text-muted-foreground text-xs mt-1">Today</p>
              </div>
              <ChevronRight className="text-muted-foreground size-4" />
            </div>
            <div className="flex py-4 justify-between items-center gap-3">
              <div className="grow shrink min-w-0 basis-[0%]">
                <p className="font-medium text-ellipsis whitespace-nowrap text-sm leading-5 overflow-hidden">
                  Best T20 death bowlers
                </p>
                <p className="text-muted-foreground text-xs mt-1">Yesterday</p>
              </div>
              <ChevronRight className="text-muted-foreground size-4" />
            </div>
          </section>
          <div className="backdrop-blur-sm bg-background/95 fixed z-40 inset-x-0 bottom-20 px-4 py-3">
            <InputGroup className="rounded-lg">
              <InputGroupInput
                defaultValue=""
                placeholder="Ask anything about cricket…"
              />
              <InputGroupButton
                size="icon-sm"
                className="bg-primary text-primary-foreground"
              >
                <ButtonIcon icon={Send} className="size-4" />
              </InputGroupButton>
            </InputGroup>
          </div>
        </main>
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
