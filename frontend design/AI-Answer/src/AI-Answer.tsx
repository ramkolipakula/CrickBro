import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import { Button, ButtonIcon, Card, CardContent } from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./AI-Answer.screen.css";

export default function AIAnswer() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex px-4 pb-24 flex-col grow shrink min-h-screen basis-[0%]">
          <header className="grid items-center grid-cols-3 h-14">
            <Button size="icon" variant="ghost" aria-label="Back">
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-center text-lg">CrickBro AI</h1>
            <div />
          </header>
          <div className="flex pt-4 flex-col grow shrink gap-6 basis-[0%]">
            <Card>
              <CardContent>
                <p className="font-medium text-base">
                  How should India pace the chase?
                </p>
              </CardContent>
            </Card>
            <section className="flex flex-col gap-4">
              <h2 className="font-semibold text-xl">
                Keep the required rate under control
              </h2>
              <p className="text-muted-foreground text-sm leading-6">
                India need 97 from 106 balls at 5.49 per over. With Kohli set
                and 7 wickets in hand, a boundary every over plus quick singles
                should keep the chase on schedule.
              </p>
              <div className="flex flex-col">
                <div className="text-sm border-t py-3">Kohli: 54* from 47</div>
                <div className="text-sm border-t py-3">
                  Partnership: 68 from 54
                </div>
                <div className="text-sm border-t py-3">
                  Zampa has 1/37 in 7 overs
                </div>
              </div>
            </section>
            <Card size="sm">
              <CardContent>
                <h3 className="font-semibold text-sm">Key recommendation</h3>
                <p className="text-muted-foreground text-sm mt-2">
                  Target 8–9 runs per over after the next drinks break.
                </p>
              </CardContent>
            </Card>
            <div className="flex mt-auto pt-4 flex-col gap-3">
              <div className="flex gap-3">
                <Button variant="outline" className="grow shrink basis-[0%]">
                  Helpful
                </Button>
                <Button variant="outline" className="grow shrink basis-[0%]">
                  Not helpful
                </Button>
              </div>
              <Button className="w-full">Ask another question</Button>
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
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <Clapperboard className="size-5" />
            <span className="text-xs">Reels</span>
          </button>
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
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
