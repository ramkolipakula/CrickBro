import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Button,
  ButtonIcon,
  Card,
  CardContent,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Series-Hub.screen.css";

export default function SeriesHub() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-4 pb-4 grow shrink basis-[0%]">
          <header className="grid py-4 items-center grid-cols-3">
            <Button
              size="icon"
              variant="ghost"
              aria-label="Back"
              className="justify-self-start"
            >
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-center text-base">
              Border-Gavaskar Trophy
            </h1>
            <div />
          </header>
          <p className="font-medium text-muted-foreground text-xs tracking-wide mb-4">
            AUSTRALIA TOUR OF INDIA · 2025
          </p>
          <Card className="mb-4">
            <CardContent className="flex flex-col gap-4">
              <div className="flex justify-between items-center">
                <span className="font-medium text-sm">India lead series</span>
                <span className="font-semibold text-lg">1–0</span>
              </div>
              <div className="text-sm flex justify-between items-center">
                <span className="text-muted-foreground">2 of 5 Tests</span>
                <span className="font-medium">Next match</span>
              </div>
              <p className="text-sm">Adelaide Oval · Oct 18</p>
              <div aria-label="Series progress" className="flex gap-2">
                <div className="rounded-full bg-primary grow shrink h-1.5 basis-[0%]" />
                <div className="rounded-full bg-primary grow shrink h-1.5 basis-[0%]" />
                <div className="rounded-full bg-muted grow shrink h-1.5 basis-[0%]" />
                <div className="rounded-full bg-muted grow shrink h-1.5 basis-[0%]" />
                <div className="rounded-full bg-muted grow shrink h-1.5 basis-[0%]" />
              </div>
            </CardContent>
          </Card>
          <Tabs defaultValue="overview">
            <TabsList className="grid grid-cols-3 w-full">
              <TabsTrigger value="overview">Overview</TabsTrigger>
              <TabsTrigger value="fixtures">Fixtures</TabsTrigger>
              <TabsTrigger value="standings">Standings</TabsTrigger>
            </TabsList>
            <TabsContent value="overview" className="mt-6">
              <section className="mb-6">
                <h2 className="font-semibold text-lg mb-3">Recent results</h2>
                <div className="flex flex-col">
                  <div className="border-b flex py-3 justify-between items-center">
                    <span className="text-sm">1st Test</span>
                    <span className="font-medium text-sm">
                      India won by 6 wickets
                    </span>
                  </div>
                  <div className="flex py-3 justify-between items-center">
                    <span className="text-sm">Warm-up</span>
                    <span className="font-medium text-sm">Match drawn</span>
                  </div>
                </div>
              </section>
              <section>
                <h2 className="font-semibold text-lg mb-3">Series leaders</h2>
                <div className="flex flex-col">
                  <div className="border-b flex py-3 justify-between items-center">
                    <div>
                      <p className="text-muted-foreground text-xs">Most runs</p>
                      <p className="font-medium text-sm">Virat Kohli</p>
                    </div>
                    <span className="font-semibold text-sm">284</span>
                  </div>
                  <div className="flex py-3 justify-between items-center">
                    <div>
                      <p className="text-muted-foreground text-xs">
                        Most wickets
                      </p>
                      <p className="font-medium text-sm">Jasprit Bumrah</p>
                    </div>
                    <span className="font-semibold text-sm">11</span>
                  </div>
                </div>
              </section>
            </TabsContent>
            <TabsContent value="fixtures" />
            <TabsContent value="standings" />
          </Tabs>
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
