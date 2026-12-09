import {
  Bell,
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import { Button, ButtonIcon, Card, CardContent } from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Match-Preview.screen.css";

export default function MatchPreview() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="mx-auto px-4 pb-24 w-full max-w-md">
          <header className="grid py-4 items-center grid-cols-3">
            <button
              aria-label="Back"
              type="button"
              className="flex justify-start items-center size-10"
            >
              <ChevronLeft className="size-6" />
            </button>
            <h1 className="font-semibold text-center text-lg">Match Preview</h1>
            <div />
          </header>
          <div className="flex flex-col gap-4">
            <Card className="rounded-xl pt-0 overflow-hidden">
              <div className="relative h-44">
                <img
                  alt="Cricket match"
                  data-authorname="Zoshua Colah"
                  data-authorurl="https://unsplash.com/@zoshuacolah"
                  data-blurhash={"LUEMT]${R8x@4cNHXMj^InRln~xa"}
                  data-photoid="Npp5wwx_xCs"
                  src={
                    "https://images.unsplash.com/photo-1750716413444-c8a957fcf35c?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw0fHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                  }
                  className="size-full object-cover"
                />
                <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent absolute inset-x-0 bottom-0 h-16" />
                <span className="font-semibold text-white text-xs tracking-wide absolute bottom-3 left-4">
                  MATCH PREVIEW
                </span>
              </div>
              <CardContent className="flex p-4 flex-col gap-2">
                <h2 className="font-semibold text-xl">India vs Australia</h2>
                <p className="text-muted-foreground text-sm">
                  2nd ODI · Tue, 15 Oct · 1:30 PM
                </p>
                <p className="text-sm">Narendra Modi Stadium, Ahmedabad</p>
              </CardContent>
            </Card>
            <div className="grid gap-3 grid-cols-2">
              <Card className="rounded-lg">
                <CardContent className="flex p-4 flex-col gap-2">
                  <h3 className="font-semibold">India</h3>
                  <p className="text-muted-foreground text-sm">W W L W W</p>
                </CardContent>
              </Card>
              <Card className="rounded-lg">
                <CardContent className="flex p-4 flex-col gap-2">
                  <h3 className="font-semibold">Australia</h3>
                  <p className="text-muted-foreground text-sm">W L W W L</p>
                </CardContent>
              </Card>
            </div>
            <Card className="rounded-lg">
              <CardContent className="flex p-4 flex-col gap-3">
                <h3 className="font-semibold">AI prediction</h3>
                <div className="text-sm flex justify-between items-center">
                  <span>India 58%</span>
                  <span className="text-muted-foreground">Australia 42%</span>
                </div>
                <div className="rounded-full bg-muted grid grid-cols-12 h-3 overflow-hidden">
                  <div className="bg-primary col-span-7" />
                  <div className="bg-secondary col-span-5" />
                </div>
              </CardContent>
            </Card>
            <Card className="rounded-lg">
              <CardContent className="flex p-4 flex-col gap-2">
                <h3 className="font-semibold">Key player matchup</h3>
                <p className="text-sm">Virat Kohli vs Pat Cummins</p>
                <p className="text-muted-foreground text-sm">
                  Kohli averages 61.4 against Australia in ODIs
                </p>
              </CardContent>
            </Card>
            <Button className="w-full">
              <ButtonIcon icon={Bell} className="size-4" />
              Set match reminder
            </Button>
          </div>
        </main>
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
