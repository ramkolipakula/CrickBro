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
  Table,
  TableBody,
  TableCell,
  TableElement,
  TableHead,
  TableHeader,
  TableRow,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Points-Table.screen.css";

export default function PointsTable() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-4 pb-24 grow shrink basis-[0%]">
          <header className="grid py-4 items-center grid-cols-3">
            <Button size="icon" variant="ghost" aria-label="Back">
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-center text-lg">Points Table</h1>
            <div />
          </header>
          <section className="flex pt-4 flex-col gap-4">
            <h2 className="font-semibold text-base">
              ICC Champions Trophy · Group A
            </h2>
            <Tabs defaultValue="a">
              <TabsList className="grid grid-cols-2 w-full">
                <TabsTrigger value="a">Group A</TabsTrigger>
                <TabsTrigger value="b">Group B</TabsTrigger>
              </TabsList>
              <TabsContent value="a">
                <div className="pt-4 overflow-x-auto">
                  <Table>
                    <TableElement>
                      <TableHeader>
                        <TableRow>
                          <TableHead className="text-xs px-2">Pos</TableHead>
                          <TableHead className="text-xs px-2">Team</TableHead>
                          <TableHead className="text-center text-xs px-2">
                            P
                          </TableHead>
                          <TableHead className="text-center text-xs px-2">
                            W
                          </TableHead>
                          <TableHead className="text-center text-xs px-2">
                            L
                          </TableHead>
                          <TableHead className="text-center text-xs px-2">
                            NRR
                          </TableHead>
                          <TableHead className="text-center text-xs px-2">
                            Pts
                          </TableHead>
                        </TableRow>
                      </TableHeader>
                      <TableBody>
                        <TableRow className="bg-accent text-accent-foreground">
                          <TableCell className="font-medium px-2">1</TableCell>
                          <TableCell className="font-medium px-2">
                            India
                          </TableCell>
                          <TableCell className="text-center px-2">3</TableCell>
                          <TableCell className="text-center px-2">3</TableCell>
                          <TableCell className="text-center px-2">0</TableCell>
                          <TableCell className="text-center px-2">
                            +1.82
                          </TableCell>
                          <TableCell className="font-medium text-center px-2">
                            6
                          </TableCell>
                        </TableRow>
                        <TableRow>
                          <TableCell className="px-2">2</TableCell>
                          <TableCell className="px-2">Pakistan</TableCell>
                          <TableCell className="text-center px-2">3</TableCell>
                          <TableCell className="text-center px-2">2</TableCell>
                          <TableCell className="text-center px-2">1</TableCell>
                          <TableCell className="text-center px-2">
                            +0.74
                          </TableCell>
                          <TableCell className="text-center px-2">4</TableCell>
                        </TableRow>
                        <TableRow>
                          <TableCell className="px-2">3</TableCell>
                          <TableCell className="px-2">New Zealand</TableCell>
                          <TableCell className="text-center px-2">3</TableCell>
                          <TableCell className="text-center px-2">1</TableCell>
                          <TableCell className="text-center px-2">2</TableCell>
                          <TableCell className="text-center px-2">
                            −0.18
                          </TableCell>
                          <TableCell className="text-center px-2">2</TableCell>
                        </TableRow>
                        <TableRow>
                          <TableCell className="px-2">4</TableCell>
                          <TableCell className="px-2">Bangladesh</TableCell>
                          <TableCell className="text-center px-2">3</TableCell>
                          <TableCell className="text-center px-2">0</TableCell>
                          <TableCell className="text-center px-2">3</TableCell>
                          <TableCell className="text-center px-2">
                            −2.36
                          </TableCell>
                          <TableCell className="text-center px-2">0</TableCell>
                        </TableRow>
                      </TableBody>
                    </TableElement>
                  </Table>
                </div>
                <p className="text-muted-foreground text-sm pt-3">
                  Top two advance to semi-finals
                </p>
              </TabsContent>
            </Tabs>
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
