import {
  Cast,
  ChevronLeft,
  Clapperboard,
  House,
  Maximize,
  MessageCircle,
  Pause,
  Play,
  SquarePlay,
} from "lucide-react";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Stream-Player.screen.css";

export default function StreamPlayer() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <div className="flex flex-col grow shrink min-h-screen basis-[0%]">
          <header className="flex relative px-4 justify-center items-center h-14">
            <button
              aria-label="Back"
              type="button"
              className="text-foreground flex absolute left-4 justify-center items-center size-9"
            >
              <ChevronLeft className="size-6" />
            </button>
            <h1 className="font-semibold text-base">India vs Australia</h1>
          </header>
          <main className="px-4 pb-24 grow shrink basis-[0%]">
            <div className="rounded-lg bg-muted relative mb-4 aspect-video overflow-hidden">
              <img
                alt="Cricket stadium at night"
                data-authorname="Zoshua Colah"
                data-authorurl="https://unsplash.com/@zoshuacolah"
                data-blurhash="LJDJa}x@90R.09Rl%Xs.4oWCs:af"
                data-photoid="uplPFLDsn84"
                src="https://images.unsplash.com/photo-1750716413756-b66624b64ce4?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwzfHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                className="size-full object-cover"
              />
              <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent absolute inset-x-0 bottom-0 h-24" />
              <div className="font-semibold rounded-md bg-black/60 text-background text-xs absolute top-3 left-3 px-2 py-1">
                LIVE · 2nd ODI
              </div>
              <button
                aria-label="Play stream"
                type="button"
                className="-translate-1/2 rounded-full bg-background/90 text-foreground flex absolute top-1/2 left-1/2 justify-center items-center size-14"
              >
                <Pause className="hidden size-7" />
                <Play className="ml-1 size-7" />
              </button>
              <Maximize className="text-background absolute top-3 right-3 size-5" />
              <div className="font-semibold whitespace-nowrap text-background text-sm absolute bottom-3 left-3">
                IND 212/3 · 32.4 ov
              </div>
            </div>
            <section className="mb-4">
              <div className="flex mb-1 items-center gap-2">
                <span className="rounded-full bg-primary size-2" />
                <h2 className="font-semibold text-lg">India vs Australia</h2>
              </div>
              <p className="text-muted-foreground text-sm">
                2nd ODI · Ahmedabad
              </p>
            </section>
            <div className="font-medium rounded-lg bg-card text-card-foreground text-sm border mb-4 px-4 py-3">
              India need 97 from 106 balls
            </div>
            <div className="border-t-border border-r-border border-b border-b-border border-l-border flex mb-4 py-2 justify-between items-center">
              <span className="font-medium text-sm">Auto (HD)</span>
              <Cast className="text-muted-foreground size-5" />
            </div>
            <div className="rounded-lg bg-muted flex px-3 py-2 justify-between items-center gap-3">
              <p className="text-sm min-w-0">
                <span className="font-medium">Priya:</span> Kohli is in control!
              </p>
              <a className="font-medium text-primary text-sm shrink-0">
                Open live chat
              </a>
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
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <MessageCircle className="size-5" />
            <span className="text-xs">AI Chat</span>
          </button>
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <SquarePlay className="size-5" />
            <span className="text-xs">Streaming</span>
          </button>
        </nav>
      </div>
    </div>
  );
}
