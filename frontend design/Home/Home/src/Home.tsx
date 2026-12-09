import {
  Bell,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import { Badge, Button, Card, CardContent } from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Home.screen.css";

export default function Home() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-4 pb-24 grow shrink basis-[0%] overflow-y-auto">
          <div className="flex py-4 justify-between items-center">
            <span className="font-bold text-sm tracking-widest">CRICKBRO</span>
            <div className="flex items-center gap-4">
              <div className="font-semibold rounded-full bg-secondary text-secondary-foreground text-sm flex justify-center items-center size-9">
                AK
              </div>
              <Bell className="size-5" />
            </div>
          </div>
          <h1 className="font-semibold text-3xl tracking-tight mb-6">
            Good evening, Arjun
          </h1>
          <section className="mb-6">
            <h2 className="font-semibold text-lg mb-3">LIVE NOW</h2>
            <Card className="pt-0 overflow-hidden">
              <div className="relative h-56">
                <img
                  alt="Cricket stadium"
                  data-authorname="Zoshua Colah"
                  data-authorurl="https://unsplash.com/@zoshuacolah"
                  data-blurhash={"LJDJa}x@90R.09Rl%Xs.4oWCs:af"}
                  data-photoid="uplPFLDsn84"
                  src={
                    "https://images.unsplash.com/photo-1750716413756-b66624b64ce4?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwzfHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                  }
                  className="size-full object-cover"
                />
                <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent text-white absolute inset-x-0 bottom-0 px-4 pt-10 pb-4">
                  <p className="font-semibold text-lg">India vs Australia</p>
                  <p className="text-white/80 text-sm">2nd ODI · Ahmedabad</p>
                  <p className="font-bold text-2xl mt-2">INDIA 212/3</p>
                  <p className="text-white/80 text-sm">32.4 overs</p>
                </div>
              </div>
              <CardContent className="flex py-4 justify-between items-center gap-3">
                <Badge variant="destructive">Live now</Badge>
                <Button>Follow live</Button>
              </CardContent>
            </Card>
          </section>
          <section className="mb-6">
            <h2 className="font-semibold text-lg mb-3">Today</h2>
            <div className="flex flex-col gap-3">
              <div className="rounded-lg bg-card border flex p-4 justify-between items-center">
                <div>
                  <p className="font-semibold">Pakistan vs England</p>
                  <p className="text-muted-foreground text-sm mt-1">Lahore</p>
                </div>
                <span className="font-medium text-sm">7:30 PM</span>
              </div>
              <div className="rounded-lg bg-card border flex p-4 justify-between items-center">
                <div>
                  <p className="font-semibold">South Africa vs New Zealand</p>
                  <p className="text-muted-foreground text-sm mt-1">
                    Cape Town
                  </p>
                </div>
                <span className="font-medium text-sm">9:00 PM</span>
              </div>
            </div>
          </section>
          <section>
            <h2 className="font-semibold text-lg mb-3">
              Your cricket briefing
            </h2>
            <Card>
              <CardContent>
                <h3 className="font-semibold">The chase is on</h3>
                <p className="text-muted-foreground text-sm leading-relaxed mt-2">
                  India need 96 from 106 balls. Kohli and Rahul have steadied
                  the innings.
                </p>
              </CardContent>
            </Card>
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
