import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Card,
  CardContent,
  Table,
  TableBody,
  TableCell,
  TableElement,
  TableRow,
  Tabs,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Player-Stats.screen.css";

export default function PlayerStats() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex mx-auto px-4 pt-4 pb-28 flex-col gap-6 w-full max-w-md">
          <header className="flex relative justify-center items-center h-10">
            <button
              aria-label="Back"
              type="button"
              className="flex absolute left-0 justify-center items-center size-10"
            >
              <ChevronLeft className="size-6" />
            </button>
            <h1 className="font-semibold text-lg">Player Stats</h1>
          </header>
          <section className="flex flex-col gap-1">
            <h2 className="font-semibold text-2xl">Virat Kohli</h2>
            <p className="text-muted-foreground text-sm">India · ODI</p>
          </section>
          <Tabs defaultValue="Career">
            <TabsList className="grid grid-cols-3 w-full">
              <TabsTrigger value="Career">Career</TabsTrigger>
              <TabsTrigger value="2025">2025</TabsTrigger>
              <TabsTrigger value="vs Teams">vs Teams</TabsTrigger>
            </TabsList>
          </Tabs>
          <section className="flex flex-col gap-3">
            <h3 className="font-semibold text-base">Batting overview</h3>
            <Card className="p-0">
              <CardContent className="flex px-0 flex-col gap-4">
                <Table>
                  <TableElement>
                    <TableBody>
                      <TableRow>
                        <TableCell className="text-muted-foreground">
                          Matches
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          295
                        </TableCell>
                        <TableCell className="text-muted-foreground">
                          Innings
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          283
                        </TableCell>
                      </TableRow>
                      <TableRow>
                        <TableCell className="text-muted-foreground">
                          Runs
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          14,181
                        </TableCell>
                        <TableCell className="text-muted-foreground">
                          Average
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          58.68
                        </TableCell>
                      </TableRow>
                      <TableRow>
                        <TableCell className="text-muted-foreground">
                          Strike rate
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          93.54
                        </TableCell>
                        <TableCell className="text-muted-foreground">
                          Hundreds
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          51
                        </TableCell>
                      </TableRow>
                      <TableRow>
                        <TableCell className="text-muted-foreground">
                          Fifties
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          74
                        </TableCell>
                        <TableCell className="text-muted-foreground">
                          Highest
                        </TableCell>
                        <TableCell className="font-medium text-right">
                          183
                        </TableCell>
                      </TableRow>
                    </TableBody>
                  </TableElement>
                </Table>
              </CardContent>
            </Card>
          </section>
          <section className="flex flex-col gap-3">
            <h3 className="font-semibold text-base">Last 5 innings</h3>
            <Card className="p-4">
              <CardContent className="flex px-0 flex-col gap-4">
                <div className="flex justify-between items-end gap-4 h-20">
                  <div className="flex flex-col items-center grow shrink gap-2 basis-[0%]">
                    <div className="rounded-xs bg-chart-1 w-full h-8" />
                    <span className="text-muted-foreground text-xs">54*</span>
                  </div>
                  <div className="flex flex-col items-center grow shrink gap-2 basis-[0%]">
                    <div className="rounded-xs bg-chart-1 w-full h-12" />
                    <span className="text-muted-foreground text-xs">88</span>
                  </div>
                  <div className="flex flex-col items-center grow shrink gap-2 basis-[0%]">
                    <div className="rounded-xs bg-chart-1 w-full h-4" />
                    <span className="text-muted-foreground text-xs">12</span>
                  </div>
                  <div className="flex flex-col items-center grow shrink gap-2 basis-[0%]">
                    <div className="rounded-xs bg-chart-1 w-full h-10" />
                    <span className="text-muted-foreground text-xs">76</span>
                  </div>
                  <div className="flex flex-col items-center grow shrink gap-2 basis-[0%]">
                    <div className="rounded-xs bg-chart-1 w-full h-16" />
                    <span className="text-muted-foreground text-xs">101</span>
                  </div>
                </div>
              </CardContent>
            </Card>
          </section>
          <Card className="p-4">
            <CardContent className="flex px-0 flex-col gap-4">
              <div className="flex justify-between items-center gap-4">
                <span className="font-semibold">Australia</span>
                <span className="text-right text-muted-foreground text-sm">
                  2,364 runs · Avg 53.72
                </span>
              </div>
            </CardContent>
          </Card>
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
