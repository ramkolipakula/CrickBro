import {
  ChevronLeft,
  ChevronRight,
  Clapperboard,
  House,
  MessageCircle,
  SlidersHorizontal,
  SquarePlay,
} from "lucide-react";
import { Tabs, TabsList, TabsTrigger } from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Fixtures.screen.css";

export default function Fixtures() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-6 pt-12 pb-28 grow shrink basis-[0%]">
          <header className="flex mb-6 justify-between items-center">
            <h1 className="font-semibold text-3xl tracking-tight">Fixtures</h1>
            <button
              aria-label="Filter fixtures"
              type="button"
              className="rounded-md text-foreground flex justify-center items-center size-10"
            >
              <SlidersHorizontal className="size-5" />
            </button>
          </header>
          <Tabs defaultValue="today">
            <TabsList className="bg-muted grid grid-cols-3 w-full">
              <TabsTrigger value="today">Today</TabsTrigger>
              <TabsTrigger value="upcoming">Upcoming</TabsTrigger>
              <TabsTrigger value="results">Results</TabsTrigger>
            </TabsList>
          </Tabs>
          <div className="flex mt-6 justify-between items-center">
            <button
              aria-label="Previous day"
              type="button"
              className="rounded-md text-muted-foreground flex justify-center items-center size-9"
            >
              <ChevronLeft className="size-5" />
            </button>
            <p className="font-semibold text-sm tracking-wide">MON, 14 OCT</p>
            <button
              aria-label="Next day"
              type="button"
              className="rounded-md text-muted-foreground flex justify-center items-center size-9"
            >
              <ChevronRight className="size-5" />
            </button>
          </div>
          <section className="mt-6">
            <h2 className="font-semibold text-base mb-3">
              International · Today
            </h2>
            <div className="rounded-lg bg-card border overflow-hidden">
              <div className="flex p-4 items-center gap-3">
                <div className="grow shrink min-w-0 basis-[0%]">
                  <div className="flex items-center gap-2">
                    <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-xs flex justify-center items-center shrink-0 size-9">
                      PAK
                    </span>
                    <span className="font-medium text-ellipsis whitespace-nowrap text-sm overflow-hidden">
                      Pakistan
                    </span>
                    <span className="text-muted-foreground text-xs">vs</span>
                    <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-xs flex justify-center items-center shrink-0 size-9">
                      ENG
                    </span>
                    <span className="font-medium text-ellipsis whitespace-nowrap text-sm overflow-hidden">
                      England
                    </span>
                  </div>
                  <p className="font-medium text-sm mt-3">7:30 PM</p>
                  <p className="text-muted-foreground text-sm mt-1">
                    Gaddafi Stadium, Lahore
                  </p>
                </div>
                <ChevronRight className="text-muted-foreground shrink-0 size-5" />
              </div>
              <div className="border-t" />
              <div className="flex p-4 items-center gap-3">
                <div className="grow shrink min-w-0 basis-[0%]">
                  <div className="flex items-center gap-2">
                    <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-xs flex justify-center items-center shrink-0 size-9">
                      SA
                    </span>
                    <span className="font-medium text-sm leading-tight grow shrink min-w-0 basis-[0%]">
                      South Africa
                    </span>
                    <span className="text-muted-foreground text-xs">vs</span>
                    <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-xs flex justify-center items-center shrink-0 size-9">
                      NZ
                    </span>
                    <span className="font-medium text-sm leading-tight grow shrink min-w-0 basis-[0%]">
                      New Zealand
                    </span>
                  </div>
                  <p className="font-medium text-sm mt-3">9:00 PM</p>
                  <p className="text-muted-foreground text-sm mt-1">
                    Newlands, Cape Town
                  </p>
                </div>
                <ChevronRight className="text-muted-foreground shrink-0 size-5" />
              </div>
            </div>
          </section>
          <section className="mt-6">
            <h2 className="font-semibold text-base mb-3">Tomorrow</h2>
            <div className="rounded-lg bg-card border overflow-hidden">
              <div className="flex p-4 items-center gap-3">
                <div className="grow shrink min-w-0 basis-[0%]">
                  <div className="flex items-center gap-2">
                    <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-xs flex justify-center items-center shrink-0 size-9">
                      IND
                    </span>
                    <span className="font-medium text-ellipsis whitespace-nowrap text-sm overflow-hidden">
                      India
                    </span>
                    <span className="text-muted-foreground text-xs">vs</span>
                    <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-xs flex justify-center items-center shrink-0 size-9">
                      AUS
                    </span>
                    <span className="font-medium text-ellipsis whitespace-nowrap text-sm overflow-hidden">
                      Australia
                    </span>
                  </div>
                  <p className="font-medium text-sm mt-3">2nd ODI · 1:30 PM</p>
                  <p className="text-muted-foreground text-sm mt-1">
                    Adelaide Oval
                  </p>
                </div>
                <ChevronRight className="text-muted-foreground shrink-0 size-5" />
              </div>
            </div>
          </section>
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
