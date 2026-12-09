import {
  ChevronRight,
  Clapperboard,
  House,
  MessageCircle,
  Search,
  SquarePlay,
} from "lucide-react";
import {
  Badge,
  Card,
  CardContent,
  CardHeader,
  CardTitle,
  Field,
  FieldLabel,
  InputGroup,
  InputGroupAddon,
  InputGroupAddonIcon,
  InputGroupInput,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Search.screen.css";

export default function Search() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-5 pt-8 pb-24">
          <h1 className="font-bold text-3xl tracking-tight mb-6">
            Search cricket
          </h1>
          <Field className="mb-8">
            <FieldLabel className="whitespace-nowrap [clip-path:inset(50%)] border-0 absolute -m-px p-0 size-px overflow-hidden">
              Search cricket
            </FieldLabel>
            <InputGroup>
              <InputGroupAddon>
                <InputGroupAddonIcon
                  icon={Search}
                  className="text-muted-foreground size-5"
                />
              </InputGroupAddon>
              <InputGroupInput
                defaultValue=""
                placeholder="Teams, players, matches"
              />
            </InputGroup>
          </Field>
          <section className="mb-8">
            <h2 className="font-semibold text-lg mb-3">Suggested searches</h2>
            <div>
              <div className="border-t-border border-r-border border-b border-b-border border-l-border flex py-3 justify-between items-center">
                <span className="text-base">Virat Kohli</span>
                <ChevronRight className="text-muted-foreground size-5" />
              </div>
              <div className="border-t-border border-r-border border-b border-b-border border-l-border flex py-3 justify-between items-center">
                <span className="text-base">India vs Australia</span>
                <ChevronRight className="text-muted-foreground size-5" />
              </div>
              <div className="flex py-3 justify-between items-center">
                <span className="text-base">Border-Gavaskar Trophy</span>
                <ChevronRight className="text-muted-foreground size-5" />
              </div>
            </div>
          </section>
          <Card className="mb-8">
            <CardHeader>
              <CardTitle>Trending topics</CardTitle>
            </CardHeader>
            <CardContent className="flex flex-wrap gap-2">
              <Badge variant="secondary">#INDvAUS</Badge>
              <Badge variant="secondary">Rohit Sharma</Badge>
              <Badge variant="secondary">Champions Trophy</Badge>
            </CardContent>
          </Card>
          <section>
            <h2 className="font-semibold text-lg mb-3">Recent</h2>
            <div>
              <div className="border-t-border border-r-border border-b border-b-border border-l-border flex py-3 justify-between items-center">
                <span className="text-base">Australia tour schedule</span>
                <ChevronRight className="text-muted-foreground size-5" />
              </div>
              <div className="flex py-3 justify-between items-center">
                <span className="text-base">Kohli career stats</span>
                <ChevronRight className="text-muted-foreground size-5" />
              </div>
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
