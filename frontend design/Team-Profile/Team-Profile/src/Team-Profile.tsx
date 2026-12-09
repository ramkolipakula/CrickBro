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
  CardHeader,
  CardTitle,
  Separator,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Team-Profile.screen.css";

export default function TeamProfile() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-4 pb-24 grow shrink basis-[0%]">
          <header className="flex relative justify-center items-center h-14">
            <Button
              size="icon"
              variant="ghost"
              aria-label="Back"
              className="absolute left-0"
            >
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-lg">India</h1>
          </header>
          <section className="text-center flex pt-4 flex-col items-center">
            <div className="font-semibold rounded-full bg-accent text-accent-foreground text-xl flex justify-center items-center size-20">
              IND
            </div>
            <p className="font-semibold text-muted-foreground text-xs tracking-widest mt-3">
              MEN’S ODI TEAM
            </p>
            <p className="font-medium text-sm mt-1">Rank #1 ODI</p>
          </section>
          <section
            aria-label="Team record"
            className="grid mt-6 gap-2 grid-cols-3"
          >
            <div className="text-center rounded-lg bg-card border p-3">
              <p className="font-semibold text-xl">28</p>
              <p className="text-muted-foreground text-xs mt-1">Wins</p>
            </div>
            <div className="text-center rounded-lg bg-card border p-3">
              <p className="font-semibold text-xl">7</p>
              <p className="text-muted-foreground text-xs mt-1">Losses</p>
            </div>
            <div className="text-center rounded-lg bg-card border p-3">
              <p className="font-semibold text-xl">2</p>
              <p className="text-muted-foreground text-xs mt-1">No result</p>
            </div>
            <p className="text-center text-muted-foreground text-xs col-span-3">
              In the last 37 matches
            </p>
          </section>
          <Tabs className="mt-6" defaultValue="overview">
            <TabsList className="grid grid-cols-3 w-full">
              <TabsTrigger value="overview">Overview</TabsTrigger>
              <TabsTrigger value="squad">Squad</TabsTrigger>
              <TabsTrigger value="results">Results</TabsTrigger>
            </TabsList>
            <TabsContent value="overview" className="mt-5">
              <section className="flex flex-col gap-4">
                <Card>
                  <CardHeader>
                    <CardTitle className="text-base">Recent form</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <div className="flex gap-3">
                      <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-sm flex justify-center items-center size-9">
                        W
                      </span>
                      <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-sm flex justify-center items-center size-9">
                        W
                      </span>
                      <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-sm flex justify-center items-center size-9">
                        W
                      </span>
                      <span className="font-semibold rounded-full bg-muted text-muted-foreground text-sm flex justify-center items-center size-9">
                        L
                      </span>
                      <span className="font-semibold rounded-full bg-secondary text-secondary-foreground text-sm flex justify-center items-center size-9">
                        W
                      </span>
                    </div>
                  </CardContent>
                </Card>
                <Card>
                  <CardHeader>
                    <CardTitle className="text-base">Next fixture</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <p className="font-medium">India vs Australia</p>
                    <p className="text-muted-foreground text-sm mt-1">
                      2nd ODI · Oct 15
                    </p>
                  </CardContent>
                </Card>
                <Card>
                  <CardHeader>
                    <CardTitle className="text-base">Top performers</CardTitle>
                  </CardHeader>
                  <CardContent className="flex flex-col gap-4">
                    <div>
                      <p className="font-medium">Virat Kohli</p>
                      <p className="text-muted-foreground text-sm mt-1">
                        1,284 runs this year
                      </p>
                    </div>
                    <Separator />
                    <div>
                      <p className="font-medium">Jasprit Bumrah</p>
                      <p className="text-muted-foreground text-sm mt-1">
                        31 wickets this year
                      </p>
                    </div>
                  </CardContent>
                </Card>
              </section>
            </TabsContent>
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
