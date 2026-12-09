import {
  ChevronLeft,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Badge,
  Button,
  ButtonIcon,
  Card,
  CardContent,
  Item,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemTitle,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Player-Profile.screen.css";

export default function PlayerProfile() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex px-4 pt-4 pb-24 flex-col grow shrink gap-6 min-h-screen basis-[0%]">
          <header className="grid items-center grid-cols-3">
            <Button size="icon" variant="ghost" aria-label="Back">
              <ButtonIcon icon={ChevronLeft} className="size-5" />
            </Button>
            <h1 className="font-semibold text-center text-lg">Virat Kohli</h1>
            <div />
          </header>
          <section className="flex items-center gap-4">
            <div className="font-semibold rounded-full bg-card text-sm border flex justify-center items-center shrink-0 size-14">
              IND
            </div>
            <div className="grow shrink min-w-0 basis-[0%]">
              <p className="text-muted-foreground text-sm">
                Batter · Right-handed
              </p>
              <div className="flex mt-2 items-center gap-2">
                <span className="font-medium text-sm">18</span>
                <Badge variant="secondary">In form</Badge>
              </div>
            </div>
          </section>
          <section className="grid gap-3 grid-cols-2">
            <Card className="shadow-none p-3 gap-1">
              <CardContent className="text-center flex p-0 flex-col items-center gap-1">
                <span className="font-semibold text-xl">1,284</span>
                <span className="text-muted-foreground text-xs">ODI runs</span>
              </CardContent>
            </Card>
            <Card className="shadow-none p-3 gap-1">
              <CardContent className="text-center flex p-0 flex-col items-center gap-1">
                <span className="font-semibold text-xl">58.36</span>
                <span className="text-muted-foreground text-xs">Average</span>
              </CardContent>
            </Card>
            <Card className="shadow-none p-3 gap-1">
              <CardContent className="text-center flex p-0 flex-col items-center gap-1">
                <span className="font-semibold text-xl">94.21</span>
                <span className="text-muted-foreground text-xs">
                  Strike rate
                </span>
              </CardContent>
            </Card>
            <Card className="shadow-none p-3 gap-1">
              <CardContent className="text-center flex p-0 flex-col items-center gap-1">
                <span className="font-semibold text-xl">4</span>
                <span className="text-muted-foreground text-xs">Hundreds</span>
              </CardContent>
            </Card>
          </section>
          <Tabs className="w-full" defaultValue="overview">
            <TabsList className="grid grid-cols-3 w-full">
              <TabsTrigger value="overview">Overview</TabsTrigger>
              <TabsTrigger value="stats">Stats</TabsTrigger>
              <TabsTrigger value="career">Career</TabsTrigger>
            </TabsList>
            <TabsContent value="overview" className="mt-5">
              <section className="mb-4">
                <h2 className="font-semibold text-base mb-3">Recent form</h2>
                <ItemGroup>
                  <Item>
                    <ItemContent>
                      <ItemTitle>54*</ItemTitle>
                      <ItemDescription>vs Australia</ItemDescription>
                    </ItemContent>
                  </Item>
                  <Item>
                    <ItemContent>
                      <ItemTitle>88</ItemTitle>
                      <ItemDescription>vs Pakistan</ItemDescription>
                    </ItemContent>
                  </Item>
                  <Item>
                    <ItemContent>
                      <ItemTitle>12</ItemTitle>
                      <ItemDescription>vs Sri Lanka</ItemDescription>
                    </ItemContent>
                  </Item>
                </ItemGroup>
              </section>
              <div className="rounded-md bg-muted text-muted-foreground text-sm p-4">
                Kohli has scored 6 consecutive 50+ scores in run chases.
              </div>
            </TabsContent>
          </Tabs>
          <Button className="mt-auto w-full">Follow player</Button>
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
