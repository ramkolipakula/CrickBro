import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Table,
  TableBody,
  TableCell,
  TableElement,
  TableHead,
  TableHeader,
  TableRow,
  Tabs,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Scorecard.screen.css";

export default function Scorecard() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex px-4 pb-24 flex-col min-h-screen">
          <header className="border-b flex relative justify-center items-center h-14">
            <button
              aria-label="Back"
              type="button"
              className="flex absolute left-0 justify-center items-center size-10"
            >
              <ChevronLeft className="size-5" />
            </button>
            <h1 className="font-semibold text-lg">Scorecard</h1>
          </header>
          <div className="grow shrink basis-[0%]">
            <section className="rounded-md bg-card text-card-foreground border flex mt-4 p-3 justify-between items-center">
              <div className="flex flex-col gap-1">
                <span className="font-semibold text-sm">India</span>
                <span className="font-bold text-xl">212/3</span>
                <span className="text-muted-foreground text-xs">
                  32.4 overs
                </span>
              </div>
              <div className="flex flex-col items-center gap-2">
                <span className="text-muted-foreground text-xs">vs</span>
                <span className="font-semibold rounded-sm bg-primary text-primary-foreground text-xs px-2 py-1">
                  Live
                </span>
              </div>
              <span className="font-semibold text-sm">Australia</span>
            </section>
            <Tabs className="mt-4" defaultValue="india">
              <TabsList className="grid grid-cols-2 w-full">
                <TabsTrigger value="india">India</TabsTrigger>
                <TabsTrigger value="australia">Australia</TabsTrigger>
              </TabsList>
            </Tabs>
            <section className="mt-5">
              <h2 className="font-semibold text-muted-foreground text-xs tracking-wide mb-2">
                INDIA · INNINGS
              </h2>
              <div className="overflow-x-auto">
                <Table>
                  <TableElement>
                    <TableHeader>
                      <TableRow className="border-b">
                        <TableHead className="text-left text-xs px-1 py-2">
                          Batter
                        </TableHead>
                        <TableHead className="text-right text-xs px-1 py-2">
                          R
                        </TableHead>
                        <TableHead className="text-right text-xs px-1 py-2">
                          B
                        </TableHead>
                        <TableHead className="text-right text-xs px-1 py-2">
                          4s
                        </TableHead>
                        <TableHead className="text-right text-xs px-1 py-2">
                          6s
                        </TableHead>
                        <TableHead className="text-right text-xs px-1 py-2">
                          SR
                        </TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      <TableRow className="border-b">
                        <TableCell className="font-medium text-xs px-1 py-2">
                          Rohit Sharma
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          38
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          29
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          5
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          1
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          131.03
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell
                          colSpan={6}
                          className="text-muted-foreground text-xs px-1 pb-2"
                        >
                          c Carey b Starc
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell className="font-medium text-xs px-1 py-2">
                          Shubman Gill
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          42
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          36
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          6
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          0
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          116.67
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell
                          colSpan={6}
                          className="text-muted-foreground text-xs px-1 pb-2"
                        >
                          lbw b Zampa
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell className="font-medium text-xs px-1 py-2">
                          Virat Kohli
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          54*
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          47
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          4
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          1
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          114.89
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell className="font-medium text-xs px-1 py-2">
                          KL Rahul
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          31*
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          28
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          2
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          0
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          110.71
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell className="text-muted-foreground text-xs px-1 py-2">
                          Extras
                        </TableCell>
                        <TableCell
                          colSpan={5}
                          className="text-right text-xs px-1 py-2"
                        >
                          12
                        </TableCell>
                      </TableRow>
                      <TableRow>
                        <TableCell className="font-semibold text-xs px-1 py-2">
                          Total
                        </TableCell>
                        <TableCell
                          colSpan={5}
                          className="font-semibold text-right text-xs px-1 py-2"
                        >
                          212/3 (32.4 ov)
                        </TableCell>
                      </TableRow>
                    </TableBody>
                  </TableElement>
                </Table>
              </div>
            </section>
            <section className="mt-5">
              <h2 className="font-semibold text-muted-foreground text-xs tracking-wide mb-2">
                BOWLING
              </h2>
              <div className="overflow-x-auto">
                <Table>
                  <TableElement>
                    <TableHeader>
                      <TableRow className="border-b">
                        <TableHead className="text-left text-xs px-1 py-2">
                          Bowler
                        </TableHead>
                        <TableHead className="text-right text-xs px-1 py-2">
                          W/R
                        </TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      <TableRow className="border-b">
                        <TableCell className="text-xs px-1 py-2">
                          Starc
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          1/44
                        </TableCell>
                      </TableRow>
                      <TableRow className="border-b">
                        <TableCell className="text-xs px-1 py-2">
                          Cummins
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          0/42
                        </TableCell>
                      </TableRow>
                      <TableRow>
                        <TableCell className="text-xs px-1 py-2">
                          Zampa
                        </TableCell>
                        <TableCell className="text-right text-xs px-1 py-2">
                          1/37
                        </TableCell>
                      </TableRow>
                    </TableBody>
                  </TableElement>
                </Table>
              </div>
            </section>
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
