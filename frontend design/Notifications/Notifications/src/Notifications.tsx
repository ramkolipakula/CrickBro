import {
  Activity,
  Bell,
  Clapperboard,
  House,
  MessageCircle,
  Play,
  Sparkles,
  SquarePlay,
} from "lucide-react";
import {
  Button,
  Item,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemMedia,
  ItemMediaIcon,
  ItemSecondaryContent,
  ItemTitle,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Notifications.screen.css";

export default function Notifications() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="mx-auto px-4 pt-12 pb-28 grow shrink w-full max-w-md basis-[0%]">
          <header className="flex mb-6 justify-between items-center gap-2">
            <h1 className="font-bold text-3xl tracking-tight">Notifications</h1>
            <Button size="sm" variant="ghost">
              Mark all read
            </Button>
          </header>
          <section className="mb-6">
            <h2 className="font-semibold text-lg mb-3">Today</h2>
            <ItemGroup>
              <Item size="sm" className="border-b">
                <ItemMedia className="rounded-full bg-secondary text-secondary-foreground">
                  <ItemMediaIcon icon={Activity} className="size-4" />
                </ItemMedia>
                <ItemContent>
                  <ItemTitle>India vs Australia</ItemTitle>
                  <ItemDescription>Kohli brings up his fifty</ItemDescription>
                </ItemContent>
                <ItemSecondaryContent>
                  <span className="text-muted-foreground text-xs">
                    2 min ago
                  </span>
                  <span className="rounded-full bg-primary size-2" />
                </ItemSecondaryContent>
              </Item>
              <Item size="sm" className="border-b">
                <ItemMedia className="rounded-full bg-secondary text-secondary-foreground">
                  <ItemMediaIcon icon={Bell} className="size-4" />
                </ItemMedia>
                <ItemContent>
                  <ItemTitle>Pakistan vs England</ItemTitle>
                  <ItemDescription>Starts in 1 hour</ItemDescription>
                </ItemContent>
                <ItemSecondaryContent>
                  <span className="text-muted-foreground text-xs">1 hour</span>
                  <span className="rounded-full bg-primary size-2" />
                </ItemSecondaryContent>
              </Item>
              <Item size="sm">
                <ItemMedia className="rounded-full bg-secondary text-secondary-foreground">
                  <ItemMediaIcon icon={Sparkles} className="size-4" />
                </ItemMedia>
                <ItemContent>
                  <ItemTitle>AI insight</ItemTitle>
                  <ItemDescription>
                    India’s win probability is now 68%
                  </ItemDescription>
                </ItemContent>
                <ItemSecondaryContent>
                  <span className="text-muted-foreground text-xs">Today</span>
                  <span className="rounded-full bg-primary size-2" />
                </ItemSecondaryContent>
              </Item>
            </ItemGroup>
          </section>
          <section>
            <h2 className="font-semibold text-lg mb-3">Yesterday</h2>
            <ItemGroup>
              <Item size="sm" className="border-b">
                <ItemMedia className="rounded-full bg-secondary text-secondary-foreground">
                  <ItemMediaIcon icon={Play} className="size-4" />
                </ItemMedia>
                <ItemContent>
                  <ItemTitle>New highlight</ItemTitle>
                  <ItemDescription>Gill’s fluent 90</ItemDescription>
                </ItemContent>
                <ItemSecondaryContent>
                  <span className="text-muted-foreground text-xs">
                    Yesterday
                  </span>
                  <span className="rounded-full bg-primary size-2" />
                </ItemSecondaryContent>
              </Item>
              <Item size="sm">
                <ItemMedia className="rounded-full bg-secondary text-secondary-foreground">
                  <ItemMediaIcon icon={Clapperboard} className="size-4" />
                </ItemMedia>
                <ItemContent>
                  <ItemTitle>Virat Kohli</ItemTitle>
                  <ItemDescription>Posted a new reel</ItemDescription>
                </ItemContent>
                <ItemSecondaryContent>
                  <span className="text-muted-foreground text-xs">
                    Yesterday
                  </span>
                  <span className="rounded-full bg-primary size-2" />
                </ItemSecondaryContent>
              </Item>
            </ItemGroup>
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
