import {
  Bookmark,
  ChevronLeft,
  Clapperboard,
  Heart,
  House,
  MessageCircle,
  Send,
  SquarePlay,
  Volume2,
  VolumeX,
} from "lucide-react";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Reel-Viewer.screen.css";

export default function ReelViewer() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <div className="flex flex-col min-h-screen">
          <main className="p-3 grow shrink h-[calc(100svh-8rem)] basis-[0%]">
            <div className="rounded-lg bg-card relative h-full overflow-hidden">
              <img
                alt="Batsman hitting a ball"
                data-authorname="Yogendra Singh"
                data-authorurl="https://unsplash.com/@yogendras31"
                data-blurhash="LpLN-;Rj.8xs_4aet7flbcWBIUof"
                data-photoid="dE3exzmYlKc"
                src="https://images.unsplash.com/photo-1593341646782-e0b495cff86d?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwxfHxjcmlja2V0JTIwYmF0c21hbiUyMGJhdHRpbmclMjBhY3Rpb258ZW58MXwxfHx8MTc5NjY2MDgzMXww&ixlib=rb-4.1.0&q=80&w=1080"
                className="size-full object-cover object-center"
              />
              <div className="flex absolute inset-x-3 top-3 justify-between items-center">
                <button
                  aria-label="Close"
                  type="button"
                  className="rounded-full bg-black/40 text-background flex justify-center items-center size-10"
                >
                  <ChevronLeft className="size-6" />
                </button>
                <button
                  aria-label="Toggle sound"
                  type="button"
                  className="rounded-full bg-black/40 text-background flex justify-center items-center size-10"
                >
                  <Volume2 className="size-5" />
                  <VolumeX className="hidden size-5" />
                </button>
              </div>
              <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent absolute inset-x-0 bottom-0 h-56" />
              <div className="text-background flex absolute right-3 bottom-4 flex-col items-center gap-5">
                <div className="flex flex-col items-center gap-1">
                  <button
                    aria-label="Like reel"
                    type="button"
                    className="flex justify-center items-center size-10"
                  >
                    <Heart className="size-7" />
                  </button>
                  <span className="text-xs">18.4K</span>
                </div>
                <div className="flex flex-col items-center gap-1">
                  <button
                    aria-label="Comments"
                    type="button"
                    className="flex justify-center items-center size-10"
                  >
                    <MessageCircle className="size-7" />
                  </button>
                  <span className="text-xs">642</span>
                </div>
                <div className="flex flex-col items-center gap-1">
                  <button
                    aria-label="Share"
                    type="button"
                    className="flex justify-center items-center size-10"
                  >
                    <Send className="size-7" />
                  </button>
                  <span className="text-xs">1.2K</span>
                </div>
                <button
                  aria-label="Save reel"
                  type="button"
                  className="flex justify-center items-center size-10"
                >
                  <Bookmark className="size-7" />
                </button>
              </div>
              <div className="text-background absolute bottom-16 left-4 max-w-[68%]">
                <p className="font-semibold text-base">Rohit Sharma</p>
                <p className="text-sm mt-1">
                  A textbook pull shot under pressure.
                </p>
                <p className="text-background/80 text-xs mt-1">
                  IND v AUS · 2nd ODI
                </p>
              </div>
              <div className="text-background text-xs flex absolute right-16 bottom-2 left-4 items-center gap-2">
                <div className="rounded-full bg-background/40 grow shrink h-1 basis-[0%] overflow-hidden">
                  <div className="rounded-full bg-background w-[56%] h-full" />
                </div>
                <span>0:18 / 0:32</span>
              </div>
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
              aria-current="page"
              type="button"
              className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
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
    </div>
  );
}
