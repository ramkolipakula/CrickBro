import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  Play,
  SquarePlay,
} from "lucide-react";
import {
  Button,
  ButtonIcon,
  Card,
  CardContent,
  Tabs,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Match-Highlights.screen.css";

export default function MatchHighlights() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-4 pb-24 grow shrink min-h-screen basis-[0%]">
          <header className="flex relative justify-center items-center h-14">
            <Button
              size="icon"
              variant="ghost"
              aria-label="Back"
              className="absolute left-0"
            >
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-lg">Highlights</h1>
          </header>
          <div className="text-center mb-4">
            <p className="font-medium text-sm">India vs Australia</p>
            <p className="text-muted-foreground text-xs">2nd ODI · Today</p>
          </div>
          <Card className="mb-4 pt-0 overflow-hidden">
            <CardContent className="flex px-0 flex-col gap-4">
              <div className="relative h-56">
                <img
                  alt="India vs Australia match"
                  data-authorname="Zoshua Colah"
                  data-authorurl="https://unsplash.com/@zoshuacolah"
                  data-blurhash={"LUEMT]${R8x@4cNHXMj^InRln~xa"}
                  data-photoid="Npp5wwx_xCs"
                  src={
                    "https://images.unsplash.com/photo-1750716413444-c8a957fcf35c?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw0fHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                  }
                  className="size-full object-cover"
                />
                <div className="flex absolute inset-0 justify-center items-center">
                  <div className="rounded-full bg-black/40 text-white flex justify-center items-center size-12">
                    <Play className="fill-white size-6" />
                  </div>
                </div>
                <div className="bg-linear-to-t from-black/80 via-black/35 to-transparent text-white absolute inset-x-0 bottom-0 p-4">
                  <h2 className="font-semibold text-lg">Gill’s fluent 90</h2>
                  <p className="text-white/80 text-sm mt-1">
                    6:12 · 1.8M views
                  </p>
                </div>
              </div>
            </CardContent>
          </Card>
          <Tabs className="mb-4" defaultValue="All">
            <TabsList className="grid grid-cols-3 w-full">
              <TabsTrigger value="All">All</TabsTrigger>
              <TabsTrigger value="Batting">Batting</TabsTrigger>
              <TabsTrigger value="Bowling">Bowling</TabsTrigger>
            </TabsList>
          </Tabs>
          <div className="flex flex-col gap-3">
            <Card className="p-0">
              <CardContent className="flex p-3 items-center gap-3">
                <div className="rounded-md relative shrink-0 size-16 overflow-hidden">
                  <img
                    alt="Kohli anchors the chase"
                    data-authorname="Zoshua Colah"
                    data-authorurl="https://unsplash.com/@zoshuacolah"
                    data-blurhash={"LUEMT]${R8x@4cNHXMj^InRln~xa"}
                    data-photoid="Npp5wwx_xCs"
                    src={
                      "https://images.unsplash.com/photo-1750716413444-c8a957fcf35c?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw0fHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                    }
                    className="size-full object-cover"
                  />
                  <div className="bg-black/25 text-white flex absolute inset-0 justify-center items-center">
                    <Play className="fill-white size-5" />
                  </div>
                </div>
                <div className="grow shrink min-w-0 basis-[0%]">
                  <h3 className="font-semibold text-sm">
                    Kohli anchors the chase
                  </h3>
                  <p className="text-muted-foreground text-xs mt-1">
                    4:28 · 842K views
                  </p>
                </div>
              </CardContent>
            </Card>
            <Card className="p-0">
              <CardContent className="flex p-3 items-center gap-3">
                <div className="rounded-md relative shrink-0 size-16 overflow-hidden">
                  <img
                    alt="Starc’s opening burst"
                    data-authorname="Zoshua Colah"
                    data-authorurl="https://unsplash.com/@zoshuacolah"
                    data-blurhash={"LUEMT]${R8x@4cNHXMj^InRln~xa"}
                    data-photoid="Npp5wwx_xCs"
                    src={
                      "https://images.unsplash.com/photo-1750716413444-c8a957fcf35c?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw0fHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                    }
                    className="size-full object-cover"
                  />
                  <div className="bg-black/25 text-white flex absolute inset-0 justify-center items-center">
                    <Play className="fill-white size-5" />
                  </div>
                </div>
                <div className="grow shrink min-w-0 basis-[0%]">
                  <h3 className="font-semibold text-sm">
                    Starc’s opening burst
                  </h3>
                  <p className="text-muted-foreground text-xs mt-1">
                    3:56 · 521K views
                  </p>
                </div>
              </CardContent>
            </Card>
            <Card className="p-0">
              <CardContent className="flex p-3 items-center gap-3">
                <div className="rounded-md relative shrink-0 size-16 overflow-hidden">
                  <img
                    alt="Maxwell clears the rope"
                    data-authorname="Zoshua Colah"
                    data-authorurl="https://unsplash.com/@zoshuacolah"
                    data-blurhash={"LUEMT]${R8x@4cNHXMj^InRln~xa"}
                    data-photoid="Npp5wwx_xCs"
                    src={
                      "https://images.unsplash.com/photo-1750716413444-c8a957fcf35c?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw0fHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                    }
                    className="size-full object-cover"
                  />
                  <div className="bg-black/25 text-white flex absolute inset-0 justify-center items-center">
                    <Play className="fill-white size-5" />
                  </div>
                </div>
                <div className="grow shrink min-w-0 basis-[0%]">
                  <h3 className="font-semibold text-sm">
                    Maxwell clears the rope
                  </h3>
                  <p className="text-muted-foreground text-xs mt-1">
                    0:42 · 304K views
                  </p>
                </div>
              </CardContent>
            </Card>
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
