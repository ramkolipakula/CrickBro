import {
  Bell,
  Cast,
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
  Link,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Streaming.screen.css";

export default function Streaming() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex px-4 pt-5 pb-28 flex-col gap-6">
          <header className="flex justify-between items-center">
            <h1 className="font-semibold text-3xl tracking-tight">Streaming</h1>
            <Button size="icon" variant="ghost" aria-label="Cast">
              <ButtonIcon icon={Cast} className="size-5" />
            </Button>
          </header>
          <Card className="pt-0 overflow-hidden">
            <CardContent className="flex px-0 flex-col gap-4">
              <div className="relative h-56">
                <img
                  alt="Cricket stadium at night"
                  data-authorname="Zoshua Colah"
                  data-authorurl="https://unsplash.com/@zoshuacolah"
                  data-blurhash={"LJDJa}x@90R.09Rl%Xs.4oWCs:af"}
                  data-photoid="uplPFLDsn84"
                  src={
                    "https://images.unsplash.com/photo-1750716413756-b66624b64ce4?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwzfHxjcmlja2V0JTIwc3RhZGl1bSUyMGNyb3dkJTIwbmlnaHQlMjBtYXRjaHxlbnwxfDB8fHwxNzk2NjYwODMxfDA&ixlib=rb-4.1.0&q=80&w=1080"
                  }
                  className="size-full object-cover"
                />
                <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent text-background absolute inset-x-0 bottom-0 px-4 pt-12 pb-4">
                  <div className="font-medium text-sm flex mb-2 items-center gap-2">
                    <span className="rounded-full bg-primary size-2" />
                    <span>LIVE · 2nd ODI</span>
                    <span className="text-background/80 text-xs ml-auto">
                      HD
                    </span>
                  </div>
                  <h2 className="font-semibold text-xl">India vs Australia</h2>
                  <p className="text-background/80 text-sm mt-1">
                    Watch the chase
                  </p>
                </div>
              </div>
            </CardContent>
          </Card>
          <section className="flex flex-col gap-3">
            <div className="flex justify-between items-center">
              <h2 className="font-semibold text-xl">Up next</h2>
              <Link variant="primary" className="text-sm">
                All matches
              </Link>
            </div>
            <Card size="sm">
              <CardContent className="flex justify-between items-center gap-3">
                <div className="flex flex-col grow shrink gap-1 min-w-0 basis-[0%]">
                  <h3 className="font-semibold text-ellipsis whitespace-nowrap overflow-hidden">
                    Pakistan vs England
                  </h3>
                  <p className="text-muted-foreground text-sm">7:30 PM</p>
                  <p className="text-muted-foreground text-sm">
                    Starts in 42 min
                  </p>
                </div>
                <Button
                  size="icon"
                  variant="ghost"
                  aria-label="Toggle match reminder"
                >
                  <ButtonIcon icon={Bell} className="size-5" />
                </Button>
              </CardContent>
            </Card>
          </section>
          <section className="flex flex-col gap-3">
            <h2 className="font-semibold text-xl">Recent highlights</h2>
            <div className="flex gap-3 overflow-x-auto">
              <Card size="sm" className="shrink-0 w-56">
                <div className="rounded-md relative h-24 overflow-hidden">
                  <img
                    alt="Cricket batsman playing a shot"
                    data-authorname="Yogendra Singh"
                    data-authorurl="https://unsplash.com/@yogendras31"
                    data-blurhash="LpLN-;Rj.8xs_4aet7flbcWBIUof"
                    data-photoid="dE3exzmYlKc"
                    src={
                      "https://images.unsplash.com/photo-1593341646782-e0b495cff86d?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwxfHxjcmlja2V0JTIwYmF0c21hbiUyMGJhdHRpbmclMjBhY3Rpb258ZW58MXwxfHx8MTc5NjY2MDgzMXww&ixlib=rb-4.1.0&q=80&w=1080"
                    }
                    className="size-full object-cover"
                  />
                  <Play className="rounded-full bg-background/90 text-foreground absolute top-1/2 left-1/2 p-2 size-8" />
                </div>
                <CardContent className="flex justify-between items-center gap-2">
                  <h3 className="font-medium text-sm leading-tight grow shrink min-w-0 basis-[0%]">
                    Gill’s elegant 90
                  </h3>
                  <span className="text-muted-foreground text-xs shrink-0">
                    4:12
                  </span>
                </CardContent>
              </Card>
              <Card size="sm" className="shrink-0 w-56">
                <div className="rounded-md relative h-24 overflow-hidden">
                  <img
                    alt="Group of people playing cricket on a field"
                    data-authorname="Craig Hughes"
                    data-authorurl="https://unsplash.com/@myb777_photography"
                    data-blurhash="LfDADQV@M|of-@WBWAof%Na#V@oM"
                    data-photoid="ReRVzRPFJzA"
                    src={
                      "https://images.unsplash.com/photo-1552435053-01c010307582?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw1fHxjcmlja2V0JTIwbWF0Y2glMjBiYXRzbWFuJTIwcGxheWluZyUyMG9uJTIwZmllbGR8ZW58MXwwfHx8MTc5NjY2MDgzMXww&ixlib=rb-4.1.0&q=80&w=1080"
                    }
                    className="size-full object-cover"
                  />
                  <Play className="rounded-full bg-background/90 text-foreground absolute top-1/2 left-1/2 p-2 size-8" />
                </div>
                <CardContent className="flex justify-between items-center gap-2">
                  <h3 className="font-medium text-sm leading-tight grow shrink min-w-0 basis-[0%]">
                    Maxwell’s big hit
                  </h3>
                  <span className="text-muted-foreground text-xs shrink-0">
                    3:48
                  </span>
                </CardContent>
              </Card>
            </div>
          </section>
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
