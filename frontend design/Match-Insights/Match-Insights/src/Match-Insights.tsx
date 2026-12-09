import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  Sparkles,
  SquarePlay,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Match-Insights.screen.css";

export default function MatchInsights() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex mx-auto px-4 pt-4 pb-24 flex-col gap-4 w-full min-h-[calc(100dvh-4.5rem)] max-w-md">
          <header className="grid items-center grid-cols-3">
            <button
              aria-label="Back"
              type="button"
              className="text-muted-foreground flex justify-start items-center size-10"
            >
              <ChevronLeft className="size-6" />
            </button>
            <h1 className="font-semibold text-center text-lg">
              Match Insights
            </h1>
            <div />
          </header>
          <p className="text-center text-muted-foreground text-sm">
            India vs Australia · 2nd ODI ·{" "}
            <span className="font-medium text-primary">LIVE</span>
          </p>
          <Card>
            <CardContent className="flex flex-col gap-4">
              <div className="flex items-center gap-2">
                <Sparkles className="text-primary size-4" />
                <h2 className="font-semibold text-base">
                  India are slightly ahead
                </h2>
              </div>
              <p className="text-muted-foreground text-sm leading-6">
                Kohli’s strike rotation has kept the required rate below 5.5.
                Australia need a wicket before the next drinks break.
              </p>
              <div className="border-t flex pt-4 flex-col gap-2">
                <p className="font-medium text-sm">Win probability</p>
                <div className="text-sm flex justify-between items-center">
                  <span>India 68%</span>
                  <span className="text-muted-foreground">Australia 32%</span>
                </div>
                <div
                  aria-label="India 68%, Australia 32%"
                  className="rounded-sm bg-secondary flex w-full h-2 overflow-hidden"
                >
                  <div className="bg-primary w-[68%] h-full" />
                  <div className="bg-secondary-foreground/30 w-[32%] h-full" />
                </div>
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Chase equation</CardTitle>
            </CardHeader>
            <CardContent>
              <p className="text-muted-foreground text-sm">
                97 runs · 106 balls · RR 5.49
              </p>
            </CardContent>
          </Card>
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Key matchup</CardTitle>
            </CardHeader>
            <CardContent className="flex flex-col gap-1">
              <p className="font-medium">Virat Kohli vs Adam Zampa</p>
              <p className="text-muted-foreground text-sm">
                Kohli 18 runs off 14 balls, 1 dismissal
              </p>
            </CardContent>
          </Card>
          <section
            aria-labelledby="momentum-heading"
            className="flex flex-col gap-3"
          >
            <h2 id="momentum-heading" className="font-semibold text-base">
              Momentum
            </h2>
            <div className="rounded-lg bg-card border p-4">
              <svg
                viewBox="0 0 300 56"
                role="img"
                ariaLabel="Five-point momentum trend"
                aria-label="Five-point momentum trend"
                className="w-full h-14"
              >
                <polyline
                  points="8,40 79,34 150,38 221,22 292,15"
                  strokeWidth="2"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  style={{ fill: "none", stroke: "var(--color-chart-1)" }}
                />
                <circle
                  cx="8"
                  cy="40"
                  r="3"
                  style={{ fill: "var(--color-chart-1)" }}
                />
                <circle
                  cx="79"
                  cy="34"
                  r="3"
                  style={{ fill: "var(--color-chart-1)" }}
                />
                <circle
                  cx="150"
                  cy="38"
                  r="3"
                  style={{ fill: "var(--color-chart-1)" }}
                />
                <circle
                  cx="221"
                  cy="22"
                  r="3"
                  style={{ fill: "var(--color-chart-1)" }}
                />
                <circle
                  cx="292"
                  cy="15"
                  r="3"
                  style={{ fill: "var(--color-chart-1)" }}
                />
              </svg>
              <p className="text-muted-foreground text-xs mt-2">Overs 28–32</p>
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
