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
  Progress,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Live-Match.screen.css";

export default function LiveMatch() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex mx-auto px-4 pt-3 pb-24 flex-col gap-4 w-full max-w-md">
          <header className="flex relative justify-center items-center min-h-10">
            <Button
              size="icon"
              variant="ghost"
              aria-label="Home"
              className="absolute left-0"
            >
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-lg">India vs Australia</h1>
          </header>
          <Card>
            <CardContent className="flex flex-col gap-4">
              <div className="text-sm flex justify-between items-center">
                <span className="text-muted-foreground">
                  2nd ODI · Ahmedabad
                </span>
                <span className="font-semibold text-primary">LIVE</span>
              </div>
              <div className="flex justify-between items-center gap-4">
                <div className="flex flex-col gap-1">
                  <span className="font-medium text-sm">India</span>
                  <span className="font-semibold text-3xl">212/3</span>
                  <span className="text-muted-foreground text-sm">
                    32.4 overs · CRR 6.49
                  </span>
                </div>
                <div className="text-right flex flex-col items-end gap-1">
                  <span className="font-medium text-sm">Australia</span>
                  <span className="font-semibold text-lg">Target 309</span>
                </div>
              </div>
              <div className="font-medium text-sm border-t pt-3">
                Need 97 runs from 106 balls
              </div>
            </CardContent>
          </Card>
          <Card size="sm">
            <CardContent className="flex flex-col gap-3">
              <div className="flex justify-between items-center">
                <span className="font-medium text-sm">Partnership</span>
                <span className="font-semibold text-sm">68 (54)</span>
              </div>
              <div className="text-sm flex justify-between items-center">
                <span>Kohli</span>
                <span className="font-medium">54* (47)</span>
              </div>
              <div className="text-sm flex justify-between items-center">
                <span>Rahul</span>
                <span className="font-medium">31* (28)</span>
              </div>
            </CardContent>
          </Card>
          <Tabs defaultValue="overview">
            <TabsList className="grid grid-cols-4 w-full">
              <TabsTrigger value="overview">Overview</TabsTrigger>
              <TabsTrigger value="scorecard">Scorecard</TabsTrigger>
              <TabsTrigger value="commentary">Commentary</TabsTrigger>
              <TabsTrigger value="insights">Insights</TabsTrigger>
            </TabsList>
            <TabsContent value="overview" className="flex mt-4 flex-col gap-4">
              <Card size="sm">
                <CardContent className="flex justify-between items-center">
                  <div className="flex flex-col gap-1">
                    <span className="text-muted-foreground text-sm">
                      Current bowler
                    </span>
                    <span className="font-medium">Pat Cummins</span>
                  </div>
                  <span className="font-medium text-sm">0/42 (6.4)</span>
                </CardContent>
              </Card>
              <Card size="sm">
                <CardContent className="flex flex-col gap-2">
                  <span className="text-muted-foreground text-sm">
                    Last over
                  </span>
                  <div className="font-medium text-sm flex justify-between items-center">
                    <span>1</span>
                    <span>4</span>
                    <span>0</span>
                    <span>1</span>
                    <span>2</span>
                    <span>1</span>
                  </div>
                </CardContent>
              </Card>
              <Card size="sm">
                <CardContent className="flex flex-col gap-4">
                  <span className="font-medium">Win probability</span>
                  <div className="flex flex-col gap-2">
                    <div className="text-sm flex justify-between items-center">
                      <span>India</span>
                      <span className="font-medium">68%</span>
                    </div>
                    <Progress value={68} />
                  </div>
                  <div className="flex flex-col gap-2">
                    <div className="text-sm flex justify-between items-center">
                      <span>Australia</span>
                      <span className="font-medium">32%</span>
                    </div>
                    <Progress value={32} />
                  </div>
                </CardContent>
              </Card>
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
