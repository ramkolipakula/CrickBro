import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Commentary.screen.css";

export default function Commentary() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <div className="pb-24 min-h-screen">
          <header className="border-t-border border-r-border border-b border-b-border border-l-border flex relative px-4 justify-center items-center h-14">
            <button
              aria-label="Back"
              type="button"
              className="flex absolute left-4 justify-center items-center size-9"
            >
              <ChevronLeft className="size-6" />
            </button>
            <h1 className="font-semibold text-lg">Commentary</h1>
          </header>
          <main className="px-4">
            <section className="border-t-border border-r-border border-b border-b-border border-l-border flex py-4 justify-between items-center">
              <div className="flex items-center gap-2">
                <span className="font-semibold text-base">India 212/3</span>
                <span className="text-muted-foreground text-sm">
                  · 32.4 ov · target 309
                </span>
              </div>
              <span className="font-semibold rounded-sm bg-primary text-primary-foreground text-xs px-2 py-1">
                LIVE
              </span>
            </section>
            <section className="pt-4">
              <div className="flex flex-col">
                <article className="border-t-border border-r-border border-b border-b-border border-l-border py-4">
                  <p className="font-semibold text-muted-foreground text-xs mb-2">
                    32.4
                  </p>
                  <p className="font-medium text-sm mb-2">Cummins to Rahul</p>
                  <p className="text-base leading-7">
                    Worked through midwicket for a single. India need 97 from
                    106.
                  </p>
                </article>
                <article className="border-t-border border-r-border border-b border-b-border border-l-border py-4">
                  <p className="font-semibold text-muted-foreground text-xs mb-2">
                    32.3
                  </p>
                  <p className="text-base leading-7">
                    Two runs, excellent placement into the deep.
                  </p>
                </article>
                <article className="border-t-border border-r-border border-b border-b-border border-l-border py-4">
                  <p className="font-semibold text-muted-foreground text-xs mb-2">
                    32.2
                  </p>
                  <p className="text-base leading-7">
                    Kohli drives firmly through cover for FOUR.
                  </p>
                </article>
                <article className="border-t-border border-r-border border-b border-b-border border-l-border py-4">
                  <p className="font-semibold text-muted-foreground text-xs mb-2">
                    32.1
                  </p>
                  <p className="text-base leading-7">
                    A dot ball, Cummins hits a good length.
                  </p>
                </article>
                <article className="py-4">
                  <p className="font-semibold text-muted-foreground text-xs mb-2">
                    Over 31
                  </p>
                  <p className="text-base leading-7">6 runs, India 208/3.</p>
                </article>
              </div>
            </section>
          </main>
        </div>
        <nav
          aria-label="Main navigation"
          className="backdrop-blur-sm bg-background/80 border-x-border border-t border-t-border border-b-border flex fixed z-50 inset-x-0 bottom-0 pb-2"
        >
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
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
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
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
